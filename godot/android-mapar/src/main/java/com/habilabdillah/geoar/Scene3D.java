package com.habilabdillah.geoar;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.SurfaceTexture;
import android.os.*;
import android.view.*;
import com.google.android.filament.*;
import com.google.android.filament.View;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Transparent 3D layer over the camera, drawn by Filament. It only draws what Ar3dPlan describes and
 * knows nothing about routes. When the device cannot run it, the caller keeps the 2D drawing.
 */
final class Scene3D extends TextureView implements Layer3D,TextureView.SurfaceTextureListener,Choreographer.FrameCallback {
    interface Source {
        /** Fills the plan and camera for this frame. Returns false when nothing may be shown. */
        boolean frame(Ar3dPlan plan,float[] camera,double[] projection,double seconds,float width,float height);
    }
    private static final long FRAME_NANOS=15_000_000L;
    private static final int MAX_PIXELS=2_600_000;
    private static final String TRIES="ar3dTries",TRIES_VERSION="ar3dTriesVersion";
    /** Glyph widths for Ar3dPlan.words. Empty until the models are loaded. */
    final Map<String,Float> advance=new HashMap<>();
    private final Source source;private final Runnable failure;
    private final SharedPreferences prefs;private final Handler main=new Handler(Looper.getMainLooper());
    private static final class Part {VertexBuffer vertices;IndexBuffer indices;Box box;}
    private static final class Pool {final List<Integer> entities=new ArrayList<>();int used,shown;}
    private final Map<String,Part> parts=new HashMap<>();
    private final Map<String,Pool> pools=new HashMap<>();
    private final Map<String,MaterialInstance> looks=new HashMap<>();
    private final Material[] materials=new Material[3];
    private Engine engine;private Renderer renderer;private Scene scene;private View view;private Camera camera;private SwapChain chain;
    private Surface surface;private IndirectLight sky;private Texture skyTexture;private ColorGrading grading;private int cameraEntity,sun;
    private final float[] cameraMatrix=new float[16];private final double[] projection=new double[16];
    private Fence first,pace;private long paceAt,restUntil;private boolean running,failed,closed,ready,drawn;private long lastFrame,startedAt;private int frames,bufferWidth,bufferHeight;
    // Lit path: fixed topology, four rotating buffers so the GPU never reads one that is being written.
    private final ByteBuffer[] ribbonPositions=new ByteBuffer[4],ribbonColours=new ByteBuffer[4];
    private final float[] ribbonXyz=new float[Ar3dPlan.RIBBON*Ar3dPlan.ribbonColumns()*3];private final byte[] ribbonRgba=new byte[Ar3dPlan.RIBBON*Ar3dPlan.ribbonColumns()*4];
    private int ribbonTurn;
    private final int path;

    /** False on devices without OpenGL ES 3, or after the graphics driver stopped the app twice while starting. */
    static boolean supported(Context c,SharedPreferences prefs){
        ActivityManager manager=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
        if(manager==null||manager.getDeviceConfigurationInfo().reqGlEsVersion<0x30000||manager.isLowRamDevice())return false;
        return prefs.getInt(TRIES_VERSION,0)!=BuildConfig.VERSION_CODE||prefs.getInt(TRIES,0)<2;
    }
    Scene3D(Context c,SharedPreferences prefs,Source source,Runnable failure){
        super(c);this.source=source;this.failure=failure;this.prefs=prefs;path=Ar3dPlan.tint(prefs.getString("pathColour","mint"));
        setOpaque(false);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);setSurfaceTextureListener(this);
    }
    @Override public Map<String,Float> advance(){return advance;}
    @Override public boolean ready(){return ready&&!failed;}
    @Override public void start(){if(running||closed)return;running=true;if(engine!=null)Choreographer.getInstance().postFrameCallback(this);}
    /** Final. A new view is made each time AR opens. */
    @Override public void close(){
        if(closed)return;closed=true;running=false;ready=false;Choreographer.getInstance().removeFrameCallback(this);
        settle();release();
    }
    private void settle(){if(prefs.getInt(TRIES,0)!=0)prefs.edit().putInt(TRIES,0).apply();}
    private void fail(Throwable why){
        if(failed)return;android.util.Log.w("MapAR3D","2D fallback",why);failed=true;ready=false;running=false;Choreographer.getInstance().removeFrameCallback(this);
        main.post(()->{close();failure.run();});
    }
    // ---- Surface ----
    private void size(SurfaceTexture texture,int w,int h){
        double shrink=Math.min(1,Math.sqrt(MAX_PIXELS/(double)Math.max(1L,(long)w*h)));
        bufferWidth=Math.max(1,(int)(w*shrink));bufferHeight=Math.max(1,(int)(h*shrink));texture.setDefaultBufferSize(bufferWidth,bufferHeight);
        if(view!=null)view.setViewport(new Viewport(0,0,bufferWidth,bufferHeight));
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture,int w,int h){
        if(closed||failed)return;size(texture,w,h);surface=new Surface(texture);
        if(engine==null)load();else attach();
    }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int w,int h){size(texture,w,h);}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture){
        if(engine!=null&&chain!=null){engine.destroySwapChain(chain);chain=null;engine.flushAndWait();}
        if(surface!=null){surface.release();surface=null;}
        return true;
    }
    /** The flat drawing stays until the first 3D picture is really on screen: compiling shaders can take a moment. */
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture){
        if(!running||ready||!drawn)return;ready=true;android.util.Log.i("MapAR3D","first frame "+bufferWidth+"x"+bufferHeight);
    }
    private void attach(){
        if(engine==null||surface==null||chain!=null)return;
        chain=engine.createSwapChain(surface,SwapChainFlags.CONFIG_TRANSPARENT);view.setViewport(new Viewport(0,0,bufferWidth,bufferHeight));
        if(running){Choreographer.getInstance().removeFrameCallback(this);Choreographer.getInstance().postFrameCallback(this);}
    }
    // ---- Loading ----
    private static ByteBuffer read(Context c,String name)throws IOException{
        try(InputStream in=c.getAssets().open("ar3d/"+name)){
            ByteArrayOutputStream out=new ByteArrayOutputStream(1<<16);byte[] chunk=new byte[1<<16];for(int n;(n=in.read(chunk))>0;)out.write(chunk,0,n);
            ByteBuffer b=ByteBuffer.allocateDirect(out.size()).order(ByteOrder.nativeOrder());b.put(out.toByteArray()).flip();return b;
        }
    }
    private void load(){
        final Context app=getContext().getApplicationContext();
        new Thread(()->{
            try{
                ByteBuffer models=read(app,"models.bin"),light=read(app,"sky.bin"),solid=read(app,"solid.filamat"),flat=read(app,"light.filamat"),glow=read(app,"glow.filamat");
                main.post(()->{
                    if(closed||failed||engine!=null)return;
                    try{create(models,light,solid,flat,glow);attach();}catch(RuntimeException|LinkageError e){fail(e);}
                });
            }catch(IOException|RuntimeException|OutOfMemoryError e){main.post(()->fail(e));}
        },"ar3d-load").start();
    }
    private void create(ByteBuffer models,ByteBuffer light,ByteBuffer... packages){
        // Written before any native call: a driver crash then counts as a failed start.
        int tries=prefs.getInt(TRIES_VERSION,0)==BuildConfig.VERSION_CODE?prefs.getInt(TRIES,0):0;
        prefs.edit().putInt(TRIES_VERSION,BuildConfig.VERSION_CODE).putInt(TRIES,tries+1).commit();
        Filament.init();engine=Engine.create(Engine.Backend.OPENGL);
        renderer=engine.createRenderer();scene=engine.createScene();view=engine.createView();
        cameraEntity=EntityManager.get().create();camera=engine.createCamera(cameraEntity);camera.setExposure(16f,1/125f,100f);
        // The transparent swap chain already keeps alpha. BlendMode.TRANSLUCENT would only add one more full-screen copy per frame.
        view.setScene(scene);view.setCamera(camera);view.setShadowingEnabled(false);
        View.MultiSampleAntiAliasingOptions smooth=new View.MultiSampleAntiAliasingOptions();smooth.enabled=true;smooth.sampleCount=4;view.setMultiSampleAntiAliasingOptions(smooth);
        view.setAntiAliasing(View.AntiAliasing.NONE);view.setDithering(View.Dithering.NONE);
        grading=new ColorGrading.Builder().toneMapper(new ToneMapper.Linear()).build(engine);view.setColorGrading(grading);
        Renderer.ClearOptions clear=new Renderer.ClearOptions();clear.clear=true;clear.clearColor=new double[]{0,0,0,0};renderer.setClearOptions(clear);
        for(int i=0;i<3;i++)materials[i]=new Material.Builder().payload(packages[i],packages[i].remaining()).build(engine);
        sky(light);models(models);ribbon();
        sun=EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f,.97f,.92f).intensity(38000).direction(-.35f,-.86f,.1f).castShadows(false).build(engine,sun);scene.addEntity(sun);
        startedAt=System.nanoTime();
    }
    private static ByteBuffer take(ByteBuffer from,int bytes){
        ByteBuffer part=from.duplicate().order(ByteOrder.nativeOrder());part.limit(from.position()+bytes);from.position(from.position()+bytes);return part.slice().order(ByteOrder.nativeOrder());
    }
    private static String text(ByteBuffer from){
        int n=from.getInt();byte[] b=new byte[n];from.get(b);from.position(from.position()+(4-n%4)%4);return new String(b,StandardCharsets.UTF_8);
    }
    private void sky(ByteBuffer b){
        int side=b.getInt(),levels=b.getInt();float[] harmonics=new float[27];for(int i=0;i<27;i++)harmonics[i]=b.getFloat();
        skyTexture=new Texture.Builder().width(side).height(side).levels(levels).sampler(Texture.Sampler.SAMPLER_CUBEMAP).format(Texture.InternalFormat.RGBA16F).build(engine);
        // Filament 1.75 (Texture.cpp, getTextureDataSize) halves an explicit height once more per level, so a full smaller level is
        // rejected as too short. Single rows are not affected: only the first level goes up in one piece.
        for(int m=0;m<levels;m++){int n=side>>m;
            if(m==0)skyTexture.setImage(engine,0,0,0,0,n,n,6,new Texture.PixelBufferDescriptor(take(b,n*n*48),Texture.Format.RGBA,Texture.Type.HALF));
            else for(int face=0;face<6;face++)for(int y=0;y<n;y++)
                skyTexture.setImage(engine,m,0,y,face,n,1,1,new Texture.PixelBufferDescriptor(take(b,n*8),Texture.Format.RGBA,Texture.Type.HALF));}
        sky=new IndirectLight.Builder().reflections(skyTexture).irradiance(3,harmonics).intensity(24000).build(engine);scene.setIndirectLight(sky);
    }
    private void models(ByteBuffer b){
        b.getInt();
        for(int k=b.getInt();k>0;k--){
            String name=text(b);boolean coloured=b.getInt()==1;int n=b.getInt(),count=b.getInt();Part part=new Part();
            part.box=new Box(b.getFloat(),b.getFloat(),b.getFloat(),b.getFloat(),b.getFloat(),b.getFloat());
            VertexBuffer.Builder v=new VertexBuffer.Builder().vertexCount(n).bufferCount(coloured?3:2)
                .attribute(VertexBuffer.VertexAttribute.POSITION,0,VertexBuffer.AttributeType.FLOAT3,0,12)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS,1,VertexBuffer.AttributeType.SHORT4,0,8).normalized(VertexBuffer.VertexAttribute.TANGENTS);
            if(coloured)v.attribute(VertexBuffer.VertexAttribute.COLOR,2,VertexBuffer.AttributeType.UBYTE4,0,4).normalized(VertexBuffer.VertexAttribute.COLOR);
            part.vertices=v.build(engine);part.vertices.setBufferAt(engine,0,take(b,n*12));part.vertices.setBufferAt(engine,1,take(b,n*8));
            if(coloured){ByteBuffer colours=take(b,n*4);part.vertices.setBufferAt(engine,2,path!=Ar3dPlan.MINT&&(name.equals("path_light")||name.equals("me_light"))?recolour(colours,Ar3dPlan.CORE_RGB[path]):colours);}
            part.indices=new IndexBuffer.Builder().indexCount(count).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine);
            part.indices.setBuffer(engine,take(b,count*2));if(count%2==1)b.getShort();
            parts.put(name,part);
        }
        for(int k=b.getInt();k>0;k--){String glyph=text(b);advance.put(glyph,b.getFloat());}
    }
    /** The light on the ground has its colour in the model. Its transparency stays. */
    private static ByteBuffer recolour(ByteBuffer from,int rgb){
        ByteBuffer out=ByteBuffer.allocateDirect(from.remaining()).order(ByteOrder.nativeOrder());
        while(from.hasRemaining()){from.get();from.get();from.get();out.put((byte)(rgb>>16)).put((byte)(rgb>>8)).put((byte)rgb).put(from.get());}
        out.flip();return out;
    }
    private void ribbon(){
        short[] index=Ar3dPlan.ribbonIndices();int n=ribbonXyz.length/3;Part part=new Part();part.box=new Box(0,0,0,60,1,60);
        part.vertices=new VertexBuffer.Builder().vertexCount(n).bufferCount(2)
            .attribute(VertexBuffer.VertexAttribute.POSITION,0,VertexBuffer.AttributeType.FLOAT3,0,12)
            .attribute(VertexBuffer.VertexAttribute.COLOR,1,VertexBuffer.AttributeType.UBYTE4,0,4).normalized(VertexBuffer.VertexAttribute.COLOR).build(engine);
        ByteBuffer b=ByteBuffer.allocateDirect(index.length*2).order(ByteOrder.nativeOrder());b.asShortBuffer().put(index);
        part.indices=new IndexBuffer.Builder().indexCount(index.length).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine);part.indices.setBuffer(engine,b);
        for(int i=0;i<4;i++){ribbonPositions[i]=ByteBuffer.allocateDirect(n*12).order(ByteOrder.nativeOrder());ribbonColours[i]=ByteBuffer.allocateDirect(n*4);}
        parts.put("ribbon",part);
    }
    // ---- Drawing ----
    @Override public void doFrame(long now){
        if(!running||engine==null||chain==null)return;
        Choreographer.getInstance().postFrameCallback(this);
        if(now-lastFrame<FRAME_NANOS)return;lastFrame=now;
        try{draw(now);}catch(RuntimeException|LinkageError e){fail(e);}
    }
    /** The first picture with objects compiles all shaders. No more frames are queued behind it, so the screen stays responsive. */
    private boolean compiling(){
        if(first==null)return false;
        if(first.wait(Fence.Mode.DONT_FLUSH,0)==Fence.FenceStatus.TIMEOUT_EXPIRED)return true;
        engine.destroyFence(first);first=null;drawn=true;return false;
    }
    /** A graphics chip that is far behind gets a rest between pictures. Without it the whole screen stops answering touches. */
    private boolean resting(long now){
        if(pace!=null&&pace.wait(Fence.Mode.DONT_FLUSH,0)!=Fence.FenceStatus.TIMEOUT_EXPIRED){
            engine.destroyFence(pace);pace=null;restUntil=now+Ar3dPlan.rest(now-paceAt);
        }
        return pace!=null?now-paceAt>=Ar3dPlan.SLOW_NANOS:now<restUntil;
    }
    private void draw(long now){
        if(compiling()||resting(now))return;
        Ar3dPlan plan=new Ar3dPlan();for(Pool p:pools.values())p.used=0;
        if(source.frame(plan,cameraMatrix,projection,(now-startedAt)/1e9,getWidth(),getHeight())){
            camera.setModelMatrix(cameraMatrix);camera.setCustomProjection(projection,Ar3dPlan.NEAR_PLANE,Ar3dPlan.FAR_PLANE);
            for(Ar3dPlan.Item item:plan.items)place(item.mesh,item.tint==Ar3dPlan.MINT?path:item.tint,item.matrix);
            if(plan.ribbon!=null){
                Ar3dPlan.ribbon(plan.ribbon,ribbonXyz,ribbonRgba,path);ribbonTurn=(ribbonTurn+1)%4;ByteBuffer at=ribbonPositions[ribbonTurn],colour=ribbonColours[ribbonTurn];
                at.clear();at.asFloatBuffer().put(ribbonXyz);colour.clear();colour.put(ribbonRgba).flip();
                VertexBuffer v=parts.get("ribbon").vertices;v.setBufferAt(engine,0,at);v.setBufferAt(engine,1,colour);
                place("ribbon",path,Ar3dPlan.matrix(0,0,0,0,0,1,1,1));
            }
        }
        for(Pool p:pools.values()){while(p.shown>p.used)scene.removeEntity(p.entities.get(--p.shown));}
        if(renderer.beginFrame(chain,now)){
            renderer.render(view);renderer.endFrame();
            if(!drawn&&!plan.items.isEmpty()){first=engine.createFence();engine.flush();}
            else if(drawn&&pace==null){pace=engine.createFence();paceAt=now;}
            if(++frames==30)settle();
        }
    }
    private void place(String mesh,int tint,float[] matrix){
        Part part=parts.get(mesh);if(part==null)return;
        String key=mesh+tint;Pool pool=pools.get(key);if(pool==null)pools.put(key,pool=new Pool());
        TransformManager transforms=engine.getTransformManager();
        if(pool.used==pool.entities.size()){
            Ar3dPlan.Look look=Ar3dPlan.look(mesh,tint);int entity=EntityManager.get().create();
            new RenderableManager.Builder(1).boundingBox(part.box).geometry(0,RenderableManager.PrimitiveType.TRIANGLES,part.vertices,part.indices)
                .material(0,material(key,look)).priority(look.priority).castShadows(false).receiveShadows(false).build(engine,entity);
            if(!transforms.hasComponent(entity))transforms.create(entity);
            pool.entities.add(entity);
        }
        int entity=pool.entities.get(pool.used++);transforms.setTransform(transforms.getInstance(entity),matrix);
        if(pool.shown<pool.used){scene.addEntity(entity);pool.shown=pool.used;}
    }
    private MaterialInstance material(String key,Ar3dPlan.Look look){
        MaterialInstance m=looks.get(key);if(m!=null)return m;
        m=materials[look.kind].createInstance();looks.put(key,m);
        if(look.base!=null)m.setParameter("base",look.base[0],look.base[1],look.base[2]);
        if(look.kind==Ar3dPlan.SOLID){m.setParameter("glow",look.glow[0],look.glow[1],look.glow[2]);m.setParameter("roughness",look.roughness);m.setParameter("metallic",look.metallic);}
        if(look.kind==Ar3dPlan.GLOW)m.setParameter("strength",1f);
        return m;
    }
    private void release(){
        Engine e=engine;engine=null;if(e==null)return;
        for(Pool p:pools.values())for(int entity:p.entities){e.destroyEntity(entity);EntityManager.get().destroy(entity);}pools.clear();
        for(MaterialInstance m:looks.values())e.destroyMaterialInstance(m);looks.clear();
        for(Part p:parts.values()){e.destroyVertexBuffer(p.vertices);e.destroyIndexBuffer(p.indices);}parts.clear();
        for(Material m:materials)if(m!=null)e.destroyMaterial(m);
        if(sun!=0){e.destroyEntity(sun);EntityManager.get().destroy(sun);}
        if(sky!=null)e.destroyIndirectLight(sky);if(skyTexture!=null)e.destroyTexture(skyTexture);
        if(view!=null)e.destroyView(view);if(grading!=null)e.destroyColorGrading(grading);if(scene!=null)e.destroyScene(scene);if(renderer!=null)e.destroyRenderer(renderer);
        if(cameraEntity!=0){e.destroyCameraComponent(cameraEntity);EntityManager.get().destroy(cameraEntity);}
        if(first!=null){e.destroyFence(first);first=null;}if(pace!=null){e.destroyFence(pace);pace=null;}
        if(chain!=null){e.destroySwapChain(chain);chain=null;}
        e.destroy();
    }
}
