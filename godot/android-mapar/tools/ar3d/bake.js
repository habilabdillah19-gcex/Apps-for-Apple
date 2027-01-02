// Writes app/src/main/assets/ar3d/{models.bin,sky.bin}. Needs Playwright with Chromium: node bake.js
const{chromium}=require('playwright'),fs=require('fs'),http=require('http'),path=require('path');
const here=__dirname,out=path.join(here,'../../app/src/main/assets/ar3d'),font=path.join(here,'../../app/src/main/assets/fonts/Quicksand-Bold.ttf');
const tangent=n=>{ // normal -> quaternion in Filament's SHORT4 tangent frame encoding
 const u=Math.abs(n[1])<.99?[0,1,0]:[1,0,0];let t=[u[1]*n[2]-u[2]*n[1],u[2]*n[0]-u[0]*n[2],u[0]*n[1]-u[1]*n[0]],l=Math.hypot(...t);t=t.map(x=>x/l);
 const b=[n[1]*t[2]-n[2]*t[1],n[2]*t[0]-n[0]*t[2],n[0]*t[1]-n[1]*t[0]];const m=[t,b,n],tr=m[0][0]+m[1][1]+m[2][2];let q;
 if(tr>0){const s=Math.sqrt(tr+1)*2;q=[(m[1][2]-m[2][1])/s,(m[2][0]-m[0][2])/s,(m[0][1]-m[1][0])/s,s/4]}
 else if(m[0][0]>m[1][1]&&m[0][0]>m[2][2]){const s=Math.sqrt(1+m[0][0]-m[1][1]-m[2][2])*2;q=[s/4,(m[1][0]+m[0][1])/s,(m[2][0]+m[0][2])/s,(m[1][2]-m[2][1])/s]}
 else if(m[1][1]>m[2][2]){const s=Math.sqrt(1+m[1][1]-m[0][0]-m[2][2])*2;q=[(m[1][0]+m[0][1])/s,s/4,(m[2][1]+m[1][2])/s,(m[2][0]-m[0][2])/s]}
 else{const s=Math.sqrt(1+m[2][2]-m[0][0]-m[1][1])*2;q=[(m[2][0]+m[0][2])/s,(m[2][1]+m[1][2])/s,s/4,(m[0][1]-m[1][0])/s]}
 l=Math.hypot(...q)*(q[3]<0?-1:1);q=q.map(x=>x/l);const e=1/32767;if(q[3]<e){const f=Math.sqrt(1-e*e);q=[q[0]*f,q[1]*f,q[2]*f,e]}
 return q.map(x=>Math.max(-32767,Math.min(32767,Math.round(x*32767))))};
const half=v=>{if(v<=0)return 0;const f=new Float32Array([v]),x=new Uint32Array(f.buffer)[0],e=((x>>23)&255)-112;if(Number.isNaN(v))throw Error('sky has no value');return e<=0?0:e>=31?0x7bff:(e<<10)|((x&0x7fffff)>>13)};
function sky(){ // small studio light: bright sky, mint and pink side lamps
 const ss=(a,b,x)=>{x=Math.min(1,Math.max(0,(x-a)/(b-a)));return x*x*(3-2*x)};
 const env=([x,y,z],r)=>{const b=.04+r*.9,L=y>0?[.75+.55*y,.86+.6*y,1+.62*y]:[.34+.12*(1+y),.35+.12*(1+y),.37+.12*(1+y)];
  const lamp=(c,w,col,g)=>{const q=Math.acos(Math.max(-1,Math.min(1,x*c[0]+y*c[1]+z*c[2]))),k=(1-ss(w-b*.6,w+b,q))*g/(1+3*r);for(let i=0;i<3;i++)L[i]+=col[i]*k};
  lamp([.35,.86,-.37],.26,[1,1,.97],7);lamp([-.80,.45,.40],.30,[.35,1,.95],2.6);lamp([.86,.3,.42],.26,[1,.42,.8],2.2);
  const k=(1-ss(.02,.12+b,Math.abs(y-.05)))*.12;return L.map(v=>Math.max(.02,v-k))};
 const face=(f,u,v)=>{const q=[[1,-v,-u],[-1,-v,u],[u,1,v],[u,-1,-v],[u,-v,1],[-u,-v,-1]][f],l=Math.hypot(...q);return q.map(a=>a/l)};
 const N=64,levels=6,sh=new Float32Array(27);for(let i=0;i<8000;i++){const y=1-2*(i+.5)/8000,p=i*2.39996,q=Math.sqrt(1-y*y),d=[q*Math.cos(p),y,q*Math.sin(p)],L=env(d,.3);for(let k=0;k<3;k++){sh[k]+=L[k]/8000;sh[3+k]+=2*L[k]*d[1]/8000;sh[6+k]+=2*L[k]*d[2]/8000;sh[9+k]+=2*L[k]*d[0]/8000}}
 const parts=[Buffer.from(new Int32Array([N,levels]).buffer),Buffer.from(sh.buffer)];
 for(let m=0;m<levels;m++){const n=N>>m,a=new Uint16Array(n*n*24);for(let f=0;f<6;f++)for(let y=0;y<n;y++)for(let x=0;x<n;x++){const L=env(face(f,(x+.5)/n*2-1,(y+.5)/n*2-1),m/(levels-1)),o=(f*n*n+y*n+x)*4;for(let k=0;k<3;k++)a[o+k]=half(L[k]);a[o+3]=0x3c00}parts.push(Buffer.from(a.buffer))}
 return Buffer.concat(parts)}
const server=http.createServer((q,r)=>{const f=q.url==='/font.ttf'?font:path.join(here,path.basename(q.url));r.setHeader('content-type',f.endsWith('.js')?'text/javascript':f.endsWith('.html')?'text/html':'font/ttf');fs.createReadStream(f).on('error',()=>r.end()).pipe(r)}).listen(0,async()=>{
 const browser=await chromium.launch(),page=await browser.newPage();page.on('pageerror',e=>{console.error(e.message);process.exit(1)});
 await page.goto(`http://localhost:${server.address().port}/bake.html`);const{meshes,adv}=await page.evaluate(async()=>{await ready;return{meshes:OUT,adv:ADV}});await browser.close();server.close();
 const parts=[],w=b=>parts.push(b),i32=(...a)=>w(Buffer.from(new Int32Array(a).buffer)),names=Object.keys(meshes);let vertices=0;
 const text=s=>{const b=Buffer.from(s,'utf8'),p=Buffer.alloc(Math.ceil(b.length/4)*4);b.copy(p);i32(b.length);w(p)};
 i32(0x3352414d,names.length);
 for(const name of names){const m=meshes[name],n=m.p.length/3,lo=[1e9,1e9,1e9],hi=[-1e9,-1e9,-1e9];if(n>65535)throw Error(name+' too large');vertices+=n;
  m.p.forEach((v,i)=>{lo[i%3]=Math.min(lo[i%3],v);hi[i%3]=Math.max(hi[i%3],v)});text(name);i32(m.c?1:0,n,m.i.length);w(Buffer.from(new Float32Array([0,1,2].map(k=>(lo[k]+hi[k])/2).concat([0,1,2].map(k=>Math.max(.001,(hi[k]-lo[k])/2)))).buffer));
  w(Buffer.from(new Float32Array(m.p).buffer));const t=new Int16Array(n*4);for(let i=0;i<n;i++)t.set(tangent(m.n.slice(i*3,i*3+3)),i*4);w(Buffer.from(t.buffer));
  if(m.c)w(Buffer.from(new Uint8Array(m.c.map(v=>Math.round(255*Math.min(1,Math.max(0,v))))).buffer));const idx=new Uint16Array(m.i.length+m.i.length%2);idx.set(m.i);w(Buffer.from(idx.buffer))}
 const keys=Object.keys(adv);i32(keys.length);for(const k of keys){text(k);w(Buffer.from(new Float32Array([adv[k]]).buffer))}
 fs.mkdirSync(out,{recursive:true});const bin=Buffer.concat(parts);fs.writeFileSync(path.join(out,'models.bin'),bin);fs.writeFileSync(path.join(out,'sky.bin'),sky());
 console.log(names.length+' meshes, '+vertices+' vertices, '+bin.length+' bytes');const big=names.map(n=>[n,meshes[n].p.length/3]).sort((a,b)=>b[1]-a[1]).slice(0,8);console.log(big.join(' '))});
