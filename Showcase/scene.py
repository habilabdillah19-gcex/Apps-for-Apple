"""Walk through the Tugu Kujang street: billboards, wall and pavement built from the photo, seen from a camera s metres along the path."""
import os,cv2,numpy as np,functools
from ground import wallx,X0 as GX0,R as GR
cv2.setNumThreads(1); HERE=os.path.dirname(os.path.abspath(__file__))
P=cv2.imread(os.path.join(HERE,'plate.png')); F,VX,VY,H,K,ZB=716.,235.,458.,1.45,1.5/1.45,46.
ph,pw=P.shape[:2]
def soft(m,s): return cv2.GaussianBlur(m,(0,0),s)
def rgba(im,a): return np.dstack([im.astype(np.float32)*a[...,None],a*255]).clip(0,255).astype(np.uint8)
def leaves(lum=(104,150)):
    g=cv2.cvtColor(P,6).astype(np.float32); return np.clip((lum[1]-g)/(lum[1]-lum[0]),0,1)
def box(u0,v0,u1,v1,f=6):
    m=np.zeros((ph,pw),np.float32); m[v0:v1,u0:u1]=1; return soft(m,f) if f else m
def layers():
    uu,vv=np.meshgrid(np.arange(pw),np.arange(ph)); L=leaves()
    # canopy over the pavement
    a=L*np.clip((404-uu)/10,0,1)*np.clip((334-vv)/14,0,1)*np.clip((uu-55)/45,0,1); Q=cv2.erode(P,np.ones((3,3))); g0=cv2.cvtColor(P,6).astype(int); a=a*np.where((P[...,1].astype(int)>P[...,0].astype(int)+3)|(g0<62),1,.0); Q=np.where(a[...,None]>.93,P,Q).astype(np.uint8); Q[:104,50:330]=Q[104:208,50:330][::-1]; a[:104,50:330]=a[104:208,50:330][::-1]; a=soft(a.astype(np.float32),.6); canopy=(rgba(Q,a)[:345,40:415],40,0)
    c2=canopy[0].copy(); y,x=np.mgrid[:c2.shape[0],:c2.shape[1]]; f=np.clip((y-84+7*np.sin(x*.55)+5*np.sin(x*.21))/9,0,1); f=np.maximum(f,np.clip((272-x+6*np.sin(y*.4))/9,0,1)); c2=(c2*f[...,None]).astype(np.uint8); canopy2=(c2,40,0)
    # shrubs behind the fence: big leaves above the pillars
    low=np.interp(uu[0],[0,60,70,122,125,150,200],[300,300,292,292,330,345,352]); a=np.clip((low[None]-vv)/8,0,1)*np.clip((uu-52)/14,0,1)*np.clip((205-uu)/22,0,1)*np.clip((vv-90)/40,0,1); a*=np.maximum(L,(uu<185)*1.)
    shrub=(rgba(P,a)[80:360,45:215],45,80)
    # pillar, front and side face
    m=np.zeros((ph*4,pw*4),np.uint8); cv2.fillPoly(m,[np.int32([(50,297),(70,293),(112,300),(120,312),(119,326),(111,332),(111,345),(116,412),(118,634),(103,637),(102,488),(76,487),(77,410),(74,330),(62,322),(50,310)])*4],255); m=cv2.resize(m,(pw,ph),interpolation=3)/255.
    pillar=(rgba(P,m.astype(np.float32))[285:645,48:124],48,285)
    # backdrop without canopy
    B=P.astype(np.float32).copy(); g=cv2.cvtColor(P,6).astype(np.float32); hsv=cv2.cvtColor(P,cv2.COLOR_BGR2HSV)
    known=((g>150)&(hsv[...,1]<70)&(vv<290)&((uu<403)|((uu>462)&(uu<590)))).astype(np.float32); known=cv2.erode(known,np.ones((5,5)))+1e-7
    mean=(B*known[...,None]).sum((0,1))/known.sum(); sky=(soft(B*known[...,None],45)+.02*mean)/(soft(known,45)+.02)[...,None]; n=cv2.resize(np.random.default_rng(2).normal(size=(9,8)).astype(np.float32),(pw,ph),interpolation=2); sky=(sky+n[...,None]*9)[:330]
    k=np.clip((398-uu)/14,0,1)*np.clip((345-vv)/12,0,1)
    edge=np.interp(np.arange(ph),[0,147,279,396],[424,418,409.3,404.7])[:,None]
    k=np.maximum(k,np.clip((edge-1.5-uu)/2,0,1)*np.clip((322-vv)/8,0,1)); k=np.maximum(k,0*np.clip((415-uu)/8,0,1)*np.clip((345-vv)/12,0,1)*np.clip((uu-398)/3,0,1)*1.0*(vv<205)*(uu<409)); k=np.maximum(k,np.clip((330-vv)/8,0,1)*soft(((uu>525)&(vv<165)).astype(np.float32),5))
    gr=((P[...,1].astype(int)>P[...,0].astype(int)+6)&(vv<312)&(uu>380)&(uu<edge-1)).astype(np.float32); k=np.maximum(k,np.clip(soft(cv2.dilate(gr,np.ones((5,5))),1)*1.5,0,1)); k=k[...,None]; full=np.zeros_like(B); full[:330]=sky; full[330:]=sky[-1:]; B=B*(1-k)+full*k
    t=B[325:480,205:330].copy(); t=t[:,::-1]; B[325:480,80:205]=t
    for v in range(150,330):
        a=int(round(edge[v,0])); f=a+1-edge[v,0]+.5; q=B[v,a:a+9]; q[q.mean(1)>56]=(50,43,39); B[v,a]=B[v,a]*min(1,max(0,f))+B[v,a-2]*(1-min(1,max(0,f)))
    B[:,602:663]=B[:,541:602][:,::-1]
    e=np.clip((489-vv)/6,0,1).astype(np.float32); back=(rgba(B,e)[:492],0,0)
    # wall panel between two pillars, flattened
    z=np.arange(6.75,8.9,1/160); y=np.arange(2.75,0,-1/170); u=(VX+F*wallx(z*K)/K/z)[None].repeat(len(y),0); v=VY-F*(y[:,None]-H)/z[None]
    w=cv2.remap(P,u.astype(np.float32),v.astype(np.float32),cv2.INTER_CUBIC); w=np.hstack([w,w[:,::-1]]); w=cv2.addWeighted(w,1.5,soft(w,3),-.5,0)
    return dict(canopy=canopy,canopy2=canopy2,shrub=shrub,pillar=pillar,back=back,wall=w)
LY=layers()
GROUND=os.environ.get('GROUND','/tmp/ground.npy')
@functools.lru_cache(1)
def ground():
    g=[np.load(GROUND)]
    while len(g)<6: g.append(cv2.resize(g[-1],None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA))
    return g
def over(o,s):
    a=s[...,3:].astype(np.uint16); o[:]=(o*(255-a)//255+s[...,:3]).clip(0,255)
def board(o,cam,name,Z,dx=0.,dy=0.,flip=False,k=1.,fade=1.,sway=0.,Z0=None,tone=1.):
    """Photo cut-out standing at depth Z; Z0 is the depth it had in the photo."""
    s,x0,y0,w,h=cam; hh,ww=o.shape[:2]; im,u0,v0=LY[name]; d=Z-s
    if d<.9 or fade<=0: return
    Z0=Z0 or Z; q=F/d; m=Z0/F*k; r=ww/w     # photo pixel -> metres -> screen
    ih,iw=im.shape[:2]; sx=-1 if flip else 1
    A=np.float32([[sx*m*q*r,sway*m*q*r,0],[0,m*q*r,0]])
    ox=(u0-VX)*m+dx+(iw*m if flip else 0); oy=H-(v0-VY)*m*1.+dy; A[0,2]=(VX+ox*q-x0)*r-sway*m*q*r*0; A[1,2]=(VY-(oy-H)*q-y0)*r
    c=A@np.float32([[0,iw,0,iw],[0,0,ih,ih],[1,1,1,1]]); a,b=c.min(1).astype(int)-1; e,f=c.max(1).astype(int)+2; a=max(a,0);b=max(b,0);e=min(e,ww);f=min(f,hh)
    if e<=a or f<=b: return
    A[:,2]-=(a,b); t=cv2.warpAffine(im,A,(e-a,f-b),flags=cv2.INTER_CUBIC if name!='back' else cv2.INTER_LINEAR)
    if fade<1: t=(t*fade).astype(np.uint8)
    if tone!=1: t[...,:3]=(t[...,:3]*tone).astype(np.uint8)
    over(o[b:f,a:e],t)
def floor(o,cam):
    s,x0,y0,w,h=cam; hh,ww=o.shape[:2]; v=y0+(np.arange(hh)+.5)*h/hh; r0=int(np.searchsorted(v,VY+F*H/(ZB-s)-3)); 
    if r0>=hh: return
    d=F*H/(v[r0:]-VY); u=x0+(np.arange(ww)+.5)*w/ww; g=ground(); foot=(d*w/ww/F*GR*K)         # texels per pixel sideways
    lz=(d*d/(F*H))*h/hh*GR*K                                                                  # and along the path
    lod=np.clip(np.floor(np.log2(np.maximum(foot,lz**.6*foot**.4))),0,5).astype(int)
    for l in np.unique(lod):
        i=np.where(lod==l)[0]; D=d[i][:,None]; X=((u[None]-VX)/F*D*K-GX0)*GR/2**l-.5; acc=0
        n=int(np.clip(np.ceil(lz[i].max()/2**l),1,6))
        for j in range(n): 
            Zt=((D+s)*K*GR+(j-(n-1)/2)/n*lz[i][:,None])/2**l-.5
            acc=acc+cv2.remap(g[l],X.astype(np.float32),np.broadcast_to(Zt,X.shape).astype(np.float32),cv2.INTER_LINEAR,borderMode=cv2.BORDER_REFLECT).astype(np.float32)
        a=(np.clip((D-5)/41,0,1)**.7*.74)*np.ones((1,ww)); a=np.where((u[None]-VX)/F*D*K>np.interp((D+s)*K,[0,5.2,9.6,19.5,46],[2.95,3.1,3.55,4.45,5.1])+.1,np.clip(a*1.2+.12,0,.93),a)[...,None]; o[r0+i[0]:r0+i[-1]+1]=acc/n*(1-a)+np.float32([146,146,145])*a
def wall(o,cam):
    """Curved wall: each screen column meets it once."""
    s,x0,y0,w,h=cam; hh,ww=o.shape[:2]; z=np.concatenate([np.arange(s+.9,s+12,.01),np.arange(s+12,45,.04)]); X=wallx(z*K)/K; uz=VX+F*X/(z-s)
    u=x0+(np.arange(ww)+.5)*w/ww; run=np.maximum.accumulate(uz); Z=np.interp(u,run,z,left=np.nan,right=np.nan); ok=np.where(np.isfinite(Z)&(u<run[-1]))[0]
    if len(ok)==0: return
    Z=Z[ok]; t=LY['wall']; n=t.shape[1]; tx=((Z-6.75)*160)%n; v=y0+(np.arange(hh)+.5)*h/hh; y=H-(v[:,None]-VY)*(Z-s)[None]/F; ty=(2.75-y)*170
    im=cv2.remap(t,np.broadcast_to(tx,ty.shape).astype(np.float32),ty.astype(np.float32),cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
    m=(y>0)&(y<np.where(True,2.5,0)); m=m[...,None]; o[:,ok]=np.where(m,im,o[:,ok])
def view(s,t,size=(656,1421),crop=(85,45,480)):
    """s metres walked, t seconds; crop is x, y, width of the window in photo pixels."""
    W,Hh=size; x0,y0,w=crop; cam=(s,x0,y0,w,w*Hh/W); o=np.zeros((Hh,W,3),np.uint8); sw=lambda k:.012*np.sin(t*1.1+k)+.006*np.sin(t*2.7+2*k)
    board(o,cam,'back',ZB); floor(o,cam)
    items=[]
    for n in range(6):
        z=14+9.*n; items.append((z,'canopy2' if n else 'canopy',dict(dx=0 if n==0 else [0,-1.4,-.5,-1.8,-1][n%5],dy=[0,.5,-.2,.7,.2][n%5],flip=False,k=1-.03*n,sway=sw(n),Z0=14,tone=1-.03*(n%3))))
    for n in range(1,6): z=14+9.*n; items.append((z+.1,'canopy2',dict(dx=[-1,-2.2,-.7,-2.6,-1.4][n%5],dy=4.6,k=1.05,sway=sw(n+3),Z0=14,tone=.93)))
    for n in range(9): items.append((7.4+3.1*n,'shrub',dict(dx=(wallx(7.4+3.1*n)-wallx(7.4)),dy=[0,.25,-.1][n%3],sway=sw(9+n)*1.6,Z0=7.4,k=[1,1.12,.94][n%3])))
    walled=False
    for z,n,kw in sorted(items,key=lambda i:-i[0]):
        if z<44: board(o,cam,n,z,fade=float(np.clip((z-s-1.6)/1.6,0,1)),**kw)
    wall(o,cam)
    for n in range(5,-1,-1): z=5.95+6*n; board(o,cam,'pillar',z,dx=wallx(z*K)-wallx(5.95*K),Z0=5.95)
    # near canopy hangs in front of the wall
    return o
