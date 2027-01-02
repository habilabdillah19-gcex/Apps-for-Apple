// Procedural meshes for the AR route. Metres, Y up, forward is -Z. Runs in a browser page (bake.js).
const V={s:(a,b)=>[a[0]-b[0],a[1]-b[1]],l:a=>Math.hypot(a[0],a[1])};
class Mesh{constructor(){this.p=[];this.n=[];this.c=[];this.i=[]}
 v(p,n,c){this.p.push(...p);this.n.push(...n);if(c)this.c.push(...c);return this.p.length/3-1}
 grid(a,b,f,closeB){const s=this.p.length/3,w=b+1;for(let i=0;i<=a;i++)for(let j=0;j<=b;j++){const q=f(i/a,j/b);this.v(q[0],q[1]||[0,1,0],q[2])}
  for(let i=0;i<a;i++)for(let j=0;j<b;j++){const k=s+i*w+j;this.i.push(k,k+1,k+w,k+1,k+w+1,k+w)}return this}
 smooth(){const P=this.p,N=new Float64Array(P.length),key=new Map(),id=[];for(let i=0;i<P.length/3;i++){const k=P.slice(i*3,i*3+3).map(x=>Math.round(x*2e4)).join();if(!key.has(k))key.set(k,i);id.push(key.get(k))}
  for(let t=0;t<this.i.length;t+=3){const[a,b,c]=this.i.slice(t,t+3),A=P.slice(a*3,a*3+3),B=P.slice(b*3,b*3+3),C=P.slice(c*3,c*3+3);const u=B.map((x,k)=>x-A[k]),w=C.map((x,k)=>x-A[k]);const m=[u[1]*w[2]-u[2]*w[1],u[2]*w[0]-u[0]*w[2],u[0]*w[1]-u[1]*w[0]];for(const q of[a,b,c])for(let k=0;k<3;k++)N[id[q]*3+k]+=m[k]}
  for(let i=0;i<P.length/3;i++){const o=id[i]*3,l=Math.hypot(N[o],N[o+1],N[o+2])||1;for(let k=0;k<3;k++)this.n[i*3+k]=N[o+k]/l}return this}}
// 2D polyline with rounded corners, densely sampled
function fillet(pts,r,step=.012){const o=[pts[0]];for(let i=1;i<pts.length-1;i++){const a=pts[i-1],b=pts[i],c=pts[i+1];let u=V.s(a,b),w=V.s(c,b);const lu=V.l(u),lw=V.l(w);u=u.map(x=>x/lu);w=w.map(x=>x/lw);const th=Math.acos(u[0]*w[0]+u[1]*w[1]);const t=Math.min(r/Math.tan(th/2),lu*.48,lw*.48);for(let k=0;k<=24;k++){const s=k/24,p=[b[0]+u[0]*t,b[1]+u[1]*t],q=[b[0]+w[0]*t,b[1]+w[1]*t];o.push([0,1].map(j=>(1-s)*(1-s)*p[j]+2*s*(1-s)*b[j]+s*s*q[j]))}}o.push(pts[pts.length-1]);
 const d=[];for(let i=0;i<o.length-1;i++){const L=V.l(V.s(o[i+1],o[i])),n=Math.max(1,Math.ceil(L/step));for(let k=0;k<n;k++)d.push([0,1].map(j=>o[i][j]+(o[i+1][j]-o[i][j])*k/n))}d.push(o[o.length-1]);return d}
// Superellipse section swept along a path, with round ends
function sweep(path,hw,h,{pow=.55,y=0,cap=true,seg=28,plane='xz'}={}){const m=new Mesh,S=[];
 const T=i=>{const a=path[Math.max(0,i-1)],b=path[Math.min(path.length-1,i+1)],d=V.s(b,a),l=V.l(d)||1;return[d[0]/l,d[1]/l]};
 const C=12;if(cap)for(let k=0;k<C;k++){const a=Math.PI/2*k/C,t=T(0);S.push([[path[0][0]-t[0]*hw*Math.cos(a),path[0][1]-t[1]*hw*Math.cos(a)],t,Math.max(.002,Math.sin(a))])}
 path.forEach((p,i)=>S.push([p,T(i),1]));const e=path.length-1;if(cap)for(let k=C-1;k>=0;k--){const a=Math.PI/2*k/C,t=T(e);S.push([[path[e][0]+t[0]*hw*Math.cos(a),path[e][1]+t[1]*hw*Math.cos(a)],t,Math.max(.002,Math.sin(a))])}
 const sg=(x,q)=>Math.sign(x)*Math.pow(Math.abs(x),q);
 m.grid(S.length-1,seg,(u,v)=>{const[p,t,s]=S[Math.round(u*(S.length-1))],a=v*2*Math.PI,cx=sg(Math.cos(a),pow)*hw*s,cy=sg(Math.sin(a),pow)*h/2*Math.pow(s,.5),x=p[0]-t[1]*cx,z=p[1]+t[0]*cx;return plane=='xz'?[[x,y+cy,z]]:[[x,z,y-cy]]});return m.smooth()}
function revolve(prof,seg=64){const m=new Mesh;m.grid(prof.length-1,seg,(u,v)=>{const q=prof[Math.round(u*(prof.length-1))],a=v*2*Math.PI;return[[q[0]*Math.cos(a),q[1],q[0]*Math.sin(a)]]});return m.smooth()}
function torus(R,r,y=0,a=128,b=24){const m=new Mesh;m.grid(a,b,(u,v)=>{const A=u*2*Math.PI,B=-v*2*Math.PI,q=R+r*Math.cos(B);return[[q*Math.cos(A),y+r*Math.sin(B),q*Math.sin(A)]]});return m.smooth()}
function flip(m){for(let i=0;i<m.i.length;i+=3){const t=m.i[i];m.i[i]=m.i[i+1];m.i[i+1]=t}for(let i=0;i<m.n.length;i++)m.n[i]*=-1;return m}
function disc(r0,r1,col,f,y=.004){const m=new Mesh;m.grid(28,72,(u,v)=>{const r=r0+(r1-r0)*u,A=v*2*Math.PI;return[[r*Math.cos(A),y,r*Math.sin(A)],[0,1,0],[...col,f(u)]]});return m}

// ---- 2D distance field to a rounded extrusion (surface nets) ----
const segD=(p,a,b)=>{const x=b[0]-a[0],y=b[1]-a[1],t=Math.min(1,Math.max(0,((p[0]-a[0])*x+(p[1]-a[1])*y)/(x*x+y*y||1)));return Math.hypot(p[0]-a[0]-t*x,p[1]-a[1]-t*y)};
const thin=(p,k)=>p.filter((_,i)=>i%k==0||i==p.length-1);
const stroke=(paths,hw)=>p=>{let d=9;for(const q of paths)for(let i=0;i<q.length-1;i++){const e=segD(p,q[i],q[i+1]);if(e<d)d=e}return d-hw};
function solid(sd,box,h,r,{res=.013,plane='xz',y=0}={}){const[x0,y0,x1,y1]=box,pad=res*3,nx=Math.ceil((x1-x0+2*pad)/res)+1,ny=Math.ceil((y1-y0+2*pad)/res)+1,nz=Math.ceil((h+2*pad)/res)+1;const ox=x0-pad,oy=y0-pad,oz=-h/2-pad;
 const D=new Float32Array(nx*ny);for(let j=0;j<ny;j++)for(let i=0;i<nx;i++)D[j*nx+i]=sd([ox+i*res,oy+j*res]);
 const d3=(d,z)=>{const a=d+r,b=Math.abs(z)-h/2+r;return Math.min(Math.max(a,b),0)+Math.hypot(Math.max(a,0),Math.max(b,0))-r};
 const G=(i,j,k)=>d3(D[j*nx+i],oz+k*res);const D2=(x,y)=>{const u=Math.min(nx-1.001,Math.max(0,(x-ox)/res)),v=Math.min(ny-1.001,Math.max(0,(y-oy)/res)),i=u|0,j=v|0,a=u-i,b=v-j,o=j*nx+i;return(D[o]*(1-a)+D[o+1]*a)*(1-b)+(D[o+nx]*(1-a)+D[o+nx+1]*a)*b};
 const m=new Mesh,id=new Map,K=(i,j,k)=>(k*ny+j)*nx+i,E=[[0,1],[2,3],[4,5],[6,7],[0,2],[1,3],[4,6],[5,7],[0,4],[1,5],[2,6],[3,7]];
 const put=(x,y2,z,n)=>plane=='xz'?m.v([x,y+z,y2],[n[0],n[2],n[1]]):m.v([x,y2,y+z],n);
 for(let k=0;k<nz-1;k++)for(let j=0;j<ny-1;j++)for(let i=0;i<nx-1;i++){if(D[j*nx+i]>res*3)continue;const g=[];let s=0;for(let q=0;q<8;q++){const v=G(i+(q&1),j+(q>>1&1),k+(q>>2));g.push(v);if(v<0)s++}if(!s||s==8)continue;let c=[0,0,0],n=0;for(const[a,b]of E)if(g[a]<0!=g[b]<0){const t=g[a]/(g[a]-g[b]);for(let q=0;q<3;q++){const A=a>>q&1,B=b>>q&1;c[q]+=A+(B-A)*t}n++}
  const X=ox+(i+c[0]/n)*res,Y=oy+(j+c[1]/n)*res,Z=oz+(k+c[2]/n)*res,e=res*1.3;const f=(x,y,z)=>d3(D2(x,y),z);let N=[f(X+e,Y,Z)-f(X-e,Y,Z),f(X,Y+e,Z)-f(X,Y-e,Z),f(X,Y,Z+e)-f(X,Y,Z-e)];const l=Math.hypot(...N)||1;N=N.map(a=>a/l);id.set(K(i,j,k),put(X,Y,Z,N))}
 const quad=(a,b,c,d,f)=>{if([a,b,c,d].some(x=>x===undefined))return;f=plane=='xz'?!f:f;f?m.i.push(a,b,c,a,c,d):m.i.push(a,c,b,a,d,c)};
 for(let k=1;k<nz-1;k++)for(let j=1;j<ny-1;j++)for(let i=1;i<nx-1;i++){if(D[j*nx+i]>res*3)continue;const a=G(i,j,k)<0;if(a!=G(i+1,j,k)<0)quad(id.get(K(i,j-1,k-1)),id.get(K(i,j,k-1)),id.get(K(i,j,k)),id.get(K(i,j-1,k)),a);if(a!=G(i,j+1,k)<0)quad(id.get(K(i-1,j,k-1)),id.get(K(i,j,k-1)),id.get(K(i,j,k)),id.get(K(i-1,j,k)),!a);if(a!=G(i,j,k+1)<0)quad(id.get(K(i-1,j-1,k)),id.get(K(i,j-1,k)),id.get(K(i,j,k)),id.get(K(i-1,j,k)),a)}
 return m}
// Soft light or shadow from a distance field
function field(sd,box,col,f,y=.004,n=56){const m=new Mesh,[a,b,c,d]=box;m.grid(n,n,(u,v)=>{const x=a+(c-a)*u,z=b+(d-b)*v;return[[x,y,z],[0,1,0],[...col,f(sd([x,z]))]]});return m}
function edt(g,w,h){const f=(a,n)=>{const d=new Float64Array(n),v=new Int32Array(n),z=new Float64Array(n+1);let k=0;z[0]=-1e20;z[1]=1e20;for(let q=1;q<n;q++){let s;do{s=(a[q]+q*q-a[v[k]]-v[k]*v[k])/(2*q-2*v[k])}while(s<=z[k]&&--k>=0);k++;v[k]=q;z[k]=s;z[k+1]=1e20}k=0;for(let q=0;q<n;q++){while(z[k+1]<q)k++;d[q]=(q-v[k])**2+a[v[k]]}return d};
 for(let x=0;x<w;x++){const c=new Float64Array(h);for(let y=0;y<h;y++)c[y]=g[y*w+x];f(c,h).forEach((q,y)=>g[y*w+x]=q)}for(let y=0;y<h;y++)f(g.slice(y*w,y*w+w),w).forEach((q,x)=>g[y*w+x]=q);return g}
const TX={};function text3(str){if(TX[str])return TX[str];const px=160,c=document.createElement('canvas'),x=c.getContext('2d',{willReadFrequently:true});x.font=`700 ${px}px Quicksand`;const w=Math.ceil(x.measureText(str).width)+48,h=px+48;c.width=w;c.height=h;x.font=`700 ${px}px Quicksand`;x.fillStyle='#fff';x.fillText(str,24,24+px*.78);const I=x.getImageData(0,0,w,h).data,A=new Float64Array(w*h),B=new Float64Array(w*h);for(let i=0;i<w*h;i++){const v=I[i*4+3]>127;A[i]=v?0:1e12;B[i]=v?1e12:0}edt(A,w,h);edt(B,w,h);const u=1/px,S=(i,j)=>{i=Math.min(w-1,Math.max(0,i));j=Math.min(h-1,Math.max(0,j));const o=j*w+i;return Math.sqrt(A[o])-Math.sqrt(B[o])};
 const W=w*u,base=24+px*.78,sd=p=>{const X=(p[0]+W/2)*px,Y=base-p[1]*px,i=Math.floor(X),j=Math.floor(Y),a=X-i,b=Y-j;return((S(i,j)*(1-a)+S(i+1,j)*a)*(1-b)+(S(i,j+1)*(1-a)+S(i+1,j+1)*a)*b)*u};const bx=[-W/2,-.05,W/2,.78];
 return TX[str]={w:W,front:solid(sd,bx,.07,.022,{res:.016,plane:'xy'}),back:solid(p=>sd(p)-.035,bx,.06,.022,{res:.02,plane:'xy',y:-.05})}}

// ---- models ----
const MINT=[0x52/255,1,0xc0/255],MAG=[1,0x4f/255,0x8b/255],AMB=[1,0xc8/255,0x61/255],BLACK=[0,0,0],PINK=[1,0xc2/255,0xd8/255];
// Closed bodies must face outwards, or back-face culling would show their inside
const volume=m=>{let v=0;const p=k=>m.p.slice(3*k,3*k+3);for(let k=0;k<m.i.length;k+=3){const a=p(m.i[k]),b=p(m.i[k+1]),c=p(m.i[k+2]);v+=a[0]*(b[1]*c[2]-b[2]*c[1])-a[1]*(b[0]*c[2]-b[2]*c[0])+a[2]*(b[0]*c[1]-b[1]*c[0])}return v};
const OUT={};const put=(name,m,color)=>{if(!color&&volume(m)<0)flip(m);OUT[name]={p:m.p,n:m.n,c:color?m.c:null,i:m.i}};
const ring=(sd,at,w)=>p=>Math.abs(sd(p)-at)-w;
const CH=thin(fillet([[-.40,.27],[0,-.25],[.40,.27]],.15),3),cd=stroke([CH],0),CB=[-.62,-.50,.62,.50];
put('path_glass',solid(p=>cd(p)-.150,CB,.07,.034,{res:.018}));
put('path_core',solid(p=>cd(p)-.082,CB,.05,.022,{res:.014,y:.032}));
put('path_rim',solid(ring(cd,.128,.011),CB,.024,.011,{res:.0105,y:.036}));
put('path_light',field(p=>cd(p),[-1.1,-.9,1.1,.9],MINT,d=>.5*Math.max(0,1-d/.55)**2,.004,40),1);
put('path_shadow',field(p=>cd(p),[-.9,-.7,.9,.7],BLACK,d=>.62*Math.max(0,1-d/.30)**1.6,.008,36),1);
// Destination pin
put('pin_body',(revolve((()=>{const R=.30,H=.98,P=[],yc=H-R,al=Math.acos(R/yc),tip=.035,tx=R*Math.sin(al),ty=yc-R*Math.cos(al);for(let k=0;k<=6;k++){const a=k/6*Math.PI*.35;P.push([Math.max(1e-4,tip*Math.sin(a)),tip*(1-Math.cos(a))])}const s0=P[6];for(let k=1;k<=16;k++){const s=k/16;P.push([s0[0]*(1-s)+tx*s-.028*Math.sin(Math.PI*s),s0[1]*(1-s)+ty*s])}for(let k=1;k<=22;k++){const a=al+(Math.PI-al)*k/22;P.push([Math.max(1e-4,R*Math.sin(a)),yc-R*Math.cos(a)])}return P})(),44)));
const ball=(n,seg)=>{const P=[];for(let k=0;k<=n;k++){const a=Math.PI*k/n;P.push([Math.max(1e-4,Math.sin(a)),-Math.cos(a)])}return (revolve(P,seg))};
put('pin_eye',ball(16,28));put('mote',ball(6,8));
put('pin_ring',torus(.46,.020,.05,72,12));put('pin_ring2',torus(.74,.010,.03,72,10));put('arrive_ring',torus(1.48,.017,.02,96,12));
put('pin_light',disc(0,1.9,MAG,u=>.55*(1-u)**1.8,.004),1);put('pin_shadow',disc(0,.62,BLACK,u=>.5*(1-u*u)**2,.010),1);
put('arrive_light',disc(0,1.48,MAG,u=>.10+.35*u**6,.003),1);
function glowBeam(w,col,a,p){const m=new Mesh;m.grid(24,16,(u,v)=>{const q=v*2-1;return[[q*w,u,0],[0,0,1],[...col,a*Math.pow(1-Math.abs(q),p)*Math.pow(1-u,1.3)*Math.min(1,u*60)]]});return m}
put('pin_beam',glowBeam(.62,MAG,.62,1.7),1);put('pin_beam2',glowBeam(.17,PINK,.95,1.4),1);
// Ring at the traveller's feet: closed segments for a good position, dashes for an uncertain one
for(const[name,R,N,fill,col]of[['me',1.66,3,.86,MINT],['me_weak',2.6,14,.5,AMB]]){
 put(name+'_light',disc(R*.55,R*1.35,col,u=>{const r=.55+.8*u;return .34*Math.exp(-(((r-1)/.10)**2))},.006),1);
 const all=new Mesh;for(let k=0;k<N;k++){const a0=k/N*2*Math.PI,a1=(k+fill)/N*2*Math.PI,p=[],n=Math.ceil(84/N);for(let i=0;i<=n;i++){const a=a0+(a1-a0)*i/n-Math.PI/2-(a1-a0)/2;p.push([R*Math.cos(a),R*Math.sin(a)])}const s=sweep(p,.009,.014,{y:.03,seg:8}),o=all.p.length/3;all.p.push(...s.p);all.n.push(...s.n);all.i.push(...s.i.map(x=>x+o))}
 put(name+'_ring',all)}
// Turn sign: a round badge with one of three arrows in front
const upright=m=>{for(const v of[m.p,m.n])for(let i=0;i<v.length;i+=3){const y=v[i+1];v[i+1]=-v[i+2];v[i+2]=y}return m};
const coin=(R,h,r)=>{const P=[[1e-4,-h]];for(let k=0;k<=8;k++){const a=-Math.PI/2+k/8*Math.PI/2;P.push([R-r+r*Math.cos(a),-h+r+r*Math.sin(a)])}for(let k=0;k<=8;k++){const a=k/8*Math.PI/2;P.push([R-r+r*Math.cos(a),h-r+r*Math.sin(a)])}P.push([1e-4,h]);return flip(revolve(P,72))};
put('turn_disc',upright(coin(.62,.06,.05)));put('turn_ring',upright(torus(.555,.030,.055,96,14)));put('turn_rim',upright(torus(.68,.011,0,96,10)));
const triSD=(pts,r)=>p=>{let d=1e9,s=1;for(let i=0,j=pts.length-1;i<pts.length;j=i++){const a=pts[i],b=pts[j];d=Math.min(d,segD(p,a,b));const c1=p[1]>=a[1],c2=p[1]<b[1],c3=(b[0]-a[0])*(p[1]-a[1])>(b[1]-a[1])*(p[0]-a[0]);if((c1&&c2&&c3)||(!c1&&!c2&&!c3))s=-s}return s*d-r};
const smin=(a,b,k)=>{const h=Math.max(k-Math.abs(a-b),0)/k;return Math.min(a,b)-h*h*k/4};
const AB=[-.44,-.44,.44,.44],icon=(name,sd)=>put(name,solid(sd,AB,.09,.035,{plane:'xy',res:.0145,y:.075}));
const bent=stroke([thin(fillet([[-.20,-.30],[-.20,.10],[.10,.10]],.22),2)],.085),bentHead=triSD([[.10,.27],[.10,-.07],[.33,.10]],.05),right=p=>smin(bent(p),bentHead(p),.03);
icon('turn_right',right);icon('turn_left',p=>right([-p[0],p[1]]));
const stem=stroke([[[0,-.30],[0,.06]]],.085),upHead=triSD([[-.18,.06],[.18,.06],[0,.31]],.05);icon('turn_up',p=>smin(stem(p),upHead(p),.03));
// Distance signs: glyph width is stored through the bounding box of the advance
for(const ch of '0123456789mk,±'){const q=text3(ch);put('g'+ch+'_glass',q.back);put('g'+ch+'_face',q.front)}
const ADV={};for(const ch of '0123456789mk,± '){const c=document.createElement('canvas').getContext('2d');c.font='700 160px Quicksand';ADV[ch]=c.measureText(ch).width/160}
