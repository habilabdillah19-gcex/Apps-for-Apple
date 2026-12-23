"""python3 frames.py OUT: renders the walk toward Tugu Kujang, one picture every 5 cm.
The app shows them in the simulator (SimulatedStreet.Walk, with the same window and steps) when it is filmed for the showcase."""
import os,sys
from multiprocessing import Pool
LEFT,TOP,WIDTH,HEIGHT,SCALE,FIRST,LAST,STEP=40,-15,860,1360,1.4,-4.,22.,.05
SIZE=(int(WIDTH*SCALE),int(HEIGHT*SCALE)); COUNT=round((LAST-FIRST)/STEP)+1
def picture(i):
    from scene import view
    s=FIRST+i*STEP; return view(s,s/1.25,SIZE,(LEFT,TOP,WIDTH))
def save(i):
    import cv2; cv2.imwrite(os.path.join(sys.argv[1],f'{i:04d}.jpg'),picture(i),[cv2.IMWRITE_JPEG_QUALITY,90])
if __name__=='__main__':
    os.makedirs(sys.argv[1],exist_ok=True)
    import ground; ground.main()
    with Pool() as p: p.map(save,range(COUNT),8)
