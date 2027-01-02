// Renders the scenes that Ar3dPlanChecks writes, with Filament for the web.
// node preview.js <plan.json> <folder with filament.js and filament.wasm> <output folder> [background.png]
const{chromium}=require('playwright'),fs=require('fs'),http=require('http'),path=require('path');
const[plan,web,out,back]=process.argv.slice(2),assets=path.join(__dirname,'../../app/src/main/assets/ar3d'),W=720,H=1560,CROP=[85,45,480,1040];
const server=http.createServer((q,r)=>{const u=q.url,f=u.startsWith('/web/')?path.join(web,path.basename(u)):u.startsWith('/assets/')?path.join(assets,path.basename(u)):path.join(__dirname,'preview.html');
 r.setHeader('content-type',f.endsWith('.js')?'text/javascript':f.endsWith('.wasm')?'application/wasm':f.endsWith('.html')?'text/html':'application/octet-stream');fs.createReadStream(f).on('error',()=>r.end()).pipe(r)}).listen(0,async()=>{
 const b=await chromium.launch({args:['--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader','--ignore-gpu-blocklist']}),p=await b.newPage();p.on('pageerror',e=>console.error(e.message));p.on('console',m=>/error|panic/i.test(m.text())&&console.error(m.text()));
 await p.goto(`http://localhost:${server.address().port}/`);await p.evaluate(([w,h])=>boot(w,h),[W,H]);const scenes=JSON.parse(fs.readFileSync(plan));
 const view=await b.newPage({viewport:{width:W,height:H}}),bg=back?'data:image/png;base64,'+fs.readFileSync(back).toString('base64'):'';
 for(const[name,scene]of Object.entries(scenes)){const raw=await p.evaluate(([s,c])=>draw(s,c),[scene,CROP]);
  // Android blends the premultiplied layer in sRGB, exactly like a canvas with premultiplied pixels.
  await view.setContent('<style>*{margin:0}</style><canvas id=c></canvas>');await view.evaluate(async([raw,bg,w,h,c])=>{const k=document.getElementById('c');k.width=w;k.height=h;const x=k.getContext('2d');if(bg){const i=new Image;i.src=bg;await i.decode();x.drawImage(i,...c,0,0,w,h);x.fillStyle='rgba(8,12,20,.18)';x.fillRect(0,0,w,h)}
   const s=atob(raw),d=x.getImageData(0,0,w,h),a=d.data;for(let y=0;y<h;y++)for(let i=0;i<w;i++){const o=(y*w+i)*4,q=((h-1-y)*w+i)*4,t=1-s.charCodeAt(q+3)/255;for(let e=0;e<3;e++)a[o+e]=Math.min(255,s.charCodeAt(q+e)+a[o+e]*t)}x.putImageData(d,0,0)},[raw,bg,W,H,CROP]);
  await view.screenshot({path:path.join(out,name+'.png')});console.log(name)}
 await b.close();server.close()});
