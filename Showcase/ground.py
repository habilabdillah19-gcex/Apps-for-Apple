"""Bakes the pavement and road of the Tugu Kujang street as a world map: x -3..7 m, z 0..48 m, colours measured in the photo."""
import os,cv2,numpy as np
R=256; X0,X1,Z1=-3.,7.,48.; W=int((X1-X0)*R); H=int(Z1*R); rng=np.random.default_rng(5)
P=cv2.imread(os.path.join(os.path.dirname(os.path.abspath(__file__)),'plate.png')).astype(np.float32)
def noise(w,h,cell,seed): return cv2.resize(np.random.default_rng(seed).normal(size=(max(2,int(h/cell)),max(2,int(w/cell)))).astype(np.float32),(w,h),interpolation=cv2.INTER_CUBIC)
wallx=lambda z:np.interp(z,[0,12,25.6,46],[-1.08,-1.12,-1.68,-2.9]); curbx=lambda z:np.interp(z,[0,5.2,9.6,19.5,46],[2.95,3.1,3.55,4.45,5.1]); tact=lambda z:np.interp(z,[0,2.4,4.2,6.9,19.5,46],[1.3,1.34,1.41,1.49,1.6,1.4])
def main():
    im=np.zeros((H,W,3),np.float32); im[:]=(115,120,123)
    # slabs: rows of 0.42 m, irregular widths; tone per slab from the photo's own spread
    z=0
    hgt=np.zeros((H,W),np.float32)
    while z<Z1:
        d=float(rng.choice([.3,.38,.45])); x=X0-rng.uniform(0,.5)
        while x<X1:
            w=float(rng.choice([.38,.5,.62,.85])); a,b,c,e=[int(v*R) for v in(x-X0,x+w-X0,z,z+d)]; a0=max(0,a)
            t=rng.normal(0,7)+(rng.random()<.16)*rng.uniform(10,24); im[c:e,a0:b]+=np.float32([t-2,t,t+1.5])+rng.normal(0,.5)
            cv2.rectangle(hgt,(a,c),(b,e),1,1); x+=w
        z+=d
    j=cv2.GaussianBlur(hgt,(0,0),.9)*1.6; g=noise(W,H,1.6,1)*7+noise(W,H,4,2)*5+noise(W,H,40,3)*4+noise(W,H,260,4)*5
    g+=(noise(W,H,2.2,8)>2.1)*28.
    im+=g[...,None]; im*=(1-.42*np.clip(j*1.3,0,1))[...,None]
    im+=(np.roll(j,2,0)*8)[...,None]
    Z=(np.arange(H)+.5)/R; Xs=X0+(np.arange(W)+.5)/R
    # tactile strip
    dx=Xs[None]-tact(Z)[:,None]; m=np.abs(dx)<.17
    u=(dx/.34+.5)*4; v=Z[:,None]*7.5; bar=np.minimum(np.abs(((v+u*1.0)%1)-.5)*2,np.abs((u%1)-.5)*2*1.6); bar=np.clip((bar-.18)*4,0,1)
    tan=np.stack([102+0*bar,130+0*bar,150+0*bar],-1)+(bar*30-16)[...,None]+g[...,None]*.9; edge=np.abs(np.abs(dx)-.17)<.008
    a=cv2.GaussianBlur(m.astype(np.float32),(0,0),1.2)[...,None]; im=im*(1-a)+tan.astype(np.float32)*a; im[edge]*=.6
    # soil along the wall
    dw=Xs[None]-wallx(Z)[:,None]; s=np.clip(1-dw/.42+noise(W,H,50,6)*.22,0,1)*.65; im=im*(1-s[...,None])+(np.float32([70,92,112])+g[...,None])*s[...,None]
    im*=(1-.45*np.exp(-np.clip(dw,0,9)/.10))[...,None]
    # drain, white line, asphalt
    dc=Xs[None]-curbx(Z)[:,None]; gr=(np.abs(dc+.42)<.13)&((Z[:,None]%1.35)<.62); grid=((Z[:,None]*22%1)<.5)^((Xs[None]*22%1)<.5); im[gr]=im[gr]*.72+(grid[gr]*52.)[:,None]
    im*=(1-.7*np.exp(-(np.abs(dc+.13)/.035)**2))[...,None]
    road=dc>0; asp=np.float32([92,90,88])+(g*1.5+noise(W,H,3,9)*5)[...,None]; im[road]=asp[road]
    ln=(dc>-.06)&(dc<.12); wh=np.float32([188,190,190])+(g*1.8)[...,None]; im[ln]=wh[ln]*(1-.18*(noise(W,H,30,7)[ln]>1))[:,None]
    im=np.clip(im,0,255).astype(np.uint8)
    # a few fallen leaves
    for k in range(70):
        z=rng.uniform(1,46); x=float(np.clip(rng.normal(-.3,.8),wallx(z)+.05,2.6)); c=(int((x-X0)*R),int(z*R)); col=[(50,125,165),(38,72,110),(60,150,190),(45,95,120)][k%4]; an=rng.uniform(0,360); L=int(R*.045)
        cv2.ellipse(im,(c[0]+3,c[1]-3),(L,L//3),an,0,360,(48,50,50),-1,16); cv2.ellipse(im,c,(L,L//3),an,0,360,col,-1,16); q=np.radians(an); cv2.line(im,(int(c[0]-L*np.cos(q)),int(c[1]-L*np.sin(q))),(int(c[0]+L*1.3*np.cos(q)),int(c[1]+L*1.3*np.sin(q))),tuple(int(v*.6) for v in col),2,16)
    # dappled shade of the canopy
    sh=np.clip(noise(W,H,170,11)*.5+noise(W,H,70,12)*.3,-1,1); im=np.clip(im*(1+.09*sh)[...,None],0,255).astype(np.uint8)
    np.save(os.environ.get('GROUND','/tmp/ground.npy'),im)
if __name__=='__main__': main()
