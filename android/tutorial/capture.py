"""Record the production beta APK on an Android emulator with an example GPS position.
The timeline is relative to the screen record start. No credentials or user GPS data are used.
"""
import json, os, re, subprocess, sys, time, threading, xml.etree.ElementTree as ET
from pathlib import Path

apk=Path(sys.argv[1]); output=Path(sys.argv[2]); output.mkdir(parents=True,exist_ok=True)
events=[]
start=0.0
def adb(*args, check=True, timeout=40):
    p=subprocess.run(["adb",*args],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=timeout)
    if check and p.returncode: raise RuntimeError(p.stdout.decode(errors="replace"))
    return p.stdout
def shell(*args,check=True,timeout=40):
    return adb("shell",*args,check=check,timeout=timeout)
def mark(name,caption):
    entry={"time":round(time.monotonic()-start,2),"event":name,"caption":caption}
    events.append(entry);print(entry,flush=True)
def tree():
    shell("uiautomator","dump","/sdcard/geoar-tutorial-ui.xml",check=False,timeout=15)
    raw=adb("exec-out","cat","/sdcard/geoar-tutorial-ui.xml",check=False)
    try:return list(ET.fromstring(raw).iter("node"))
    except ET.ParseError:return []
def find(text,exact=False,enabled=True):
    for n in tree():
        if enabled and n.get("enabled")!="true":continue
        a=n.get("text",""); b=n.get("content-desc","")
        if (a.casefold()==text.casefold() or b.casefold()==text.casefold()) if exact else (text.casefold() in (a+" "+b).casefold()):
            m=re.findall(r"\d+",n.get("bounds",""))
            if len(m)==4:
                x1,y1,x2,y2=map(int,m)
                if x2>x1 and y2>y1:return (x1+x2)//2,(y1+y2)//2
    return None
def tap(text,exact=False,tries=3,enabled=True):
    for _ in range(tries):
        p=find(text,exact,enabled)
        if p:
            shell("input","tap",str(p[0]),str(p[1]));time.sleep(.7);return True
        time.sleep(.8)
    return False
def wait_for(text,exact=False,seconds=20,enabled=True):
    limit=time.monotonic()+seconds
    while time.monotonic()<limit:
        if find(text,exact,enabled):return True
        time.sleep(1)
    return False
def shot(name):
    (output/(name+".png")).write_bytes(adb("exec-out","screencap","-p",timeout=15))
def dump(name):
    shell("uiautomator","dump","/sdcard/geoar-tutorial-ui.xml",check=False)
    (output/(name+".xml")).write_bytes(adb("exec-out","cat","/sdcard/geoar-tutorial-ui.xml",check=False))
def geo_loop(stop,position):
    while not stop.is_set():
        try:adb("emu","geo","fix",str(position[0]),str(position[1]),check=False,timeout=5)
        except Exception:pass
        stop.wait(1.2)

adb("wait-for-device")
shell("wm","size","720x1440")
shell("wm","density","320")
shell("settings","put","system","show_touches","1")
shell("settings","put","global","window_animation_scale","1")
shell("settings","put","global","transition_animation_scale","1")
shell("settings","put","global","animator_duration_scale","1")
shell("settings","put","secure","location_mode","3",check=False)
shell("cmd","location","set-location-enabled","true",check=False)
shell("input","keyevent","82",check=False)
adb("install","-r",str(apk),timeout=120)
position=[106.7903,-6.5950]; stop=threading.Event()
threading.Thread(target=geo_loop,args=(stop,position),daemon=True).start()
time.sleep(3)
remote="/sdcard/geoar-tutorial.mp4"
shell("rm","-f",remote)
record=subprocess.Popen(["adb","shell","screenrecord","--bit-rate","5000000","--time-limit","180",remote],stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
start=time.monotonic(); status={}
try:
    mark("launch","Buka GeoAR di Android")
    shell("am","start","-n","com.habilabdillah.geoar/.MainActivity")
    time.sleep(3)
    shot("01-launch")
    mark("permission","Izinkan lokasi saat aplikasi digunakan")
    ok=tap("While using the app",tries=2) or tap("Saat aplikasi digunakan",tries=1)
    if not ok:
        shell("pm","grant","com.habilabdillah.geoar","android.permission.ACCESS_COARSE_LOCATION",check=False)
        shell("pm","grant","com.habilabdillah.geoar","android.permission.ACCESS_FINE_LOCATION",check=False)
        shell("am","start","-n","com.habilabdillah.geoar/.MainActivity")
    status["permission_tapped"]=ok
    time.sleep(3)
    mark("gps","Peta memusat pada GPS contoh di Bogor")
    status["gps_ready"]=wait_for("GPS aktif",seconds=15)
    tap("GPS saya",tries=1)
    time.sleep(2.5)
    shot("02-map");dump("02-map")
    # A small natural touch gesture, then return to the GPS position.
    shell("input","swipe","360","640","470","590","600")
    time.sleep(1.2);tap("GPS saya",tries=1);time.sleep(1.2)
    mark("search","Cari tujuan publik, Kebun Raya Bogor")
    if not tap("Cari tempat atau alamat",tries=1):shell("input","tap","210","142")
    for word in ("Kebun","%sRaya","%sBogor"):
        shell("input","text",word);time.sleep(.45)
    tap("Cari",exact=True,tries=2)
    found=wait_for("Hasil pencarian",seconds=20,enabled=False)
    if found:
        shot("03-search")
        # Dialog row contains the Nominatim display name.
        tap("Kebun Raya Bogor",tries=2)
        time.sleep(3)
        status["search_success"]=True
    else:
        status["search_success"]=False
        mark("map_destination","Alternatif, tekan lama titik tujuan pada peta")
        shell("input","keyevent","4",check=False)
        tap("GPS saya",tries=1);time.sleep(2)
        shell("input","swipe","488","590","488","590","1000")
        time.sleep(2)
    shot("04-destination");dump("04-destination")
    mark("route","Ketuk Hitung rute untuk moda mobil")
    status["route_tapped"]=tap("Hitung rute",exact=True,tries=3)
    routed=wait_for("Petunjuk",exact=True,seconds=26)
    status["route_success"]=routed
    if routed:
        mark("route_ready","Lihat garis rute, jarak, dan perkiraan waktu")
        time.sleep(4);shot("05-route");dump("05-route")
        mark("steps","Buka daftar petunjuk perjalanan")
        tap("Petunjuk",exact=True,tries=1);time.sleep(3)
        shot("06-steps");tap("Tutup",exact=True,tries=1)
        mark("navigation","Mulai navigasi dan ikuti arahan pada layar")
        status["navigation_started"]=tap("Mulai navigasi",exact=True,tries=2)
        time.sleep(5)
        # Synthetic GPS movement a short distance from the start, not a real field test.
        position[:]=[106.7905,-6.5949];time.sleep(4)
        shot("07-navigation");dump("07-navigation")
        tap("Akhiri navigasi",exact=True,tries=2);time.sleep(1.5)
    else:
        mark("route_error","Jika rute belum tersedia, cek koneksi dan GPS")
        shot("05-route-error");dump("05-route-error");time.sleep(3)
    mark("favorites","Simpan tujuan agar mudah dibuka lagi")
    if tap("Simpan",exact=True,tries=2):
        if tap("Tambah / hapus favorit",tries=2):
            time.sleep(2);tap("Tujuan tersimpan",exact=True,tries=2);time.sleep(3)
            shot("08-favorites")
    dump("final")
    time.sleep(2)
finally:
    stop.set()
    (output/"timeline.json").write_text(json.dumps({"events":events,"status":status},ensure_ascii=False,indent=2))
    shell("pkill","-INT","screenrecord",check=False)
    try:record.wait(timeout=15)
    except subprocess.TimeoutExpired:record.terminate()
    time.sleep(2)
    adb("pull",remote,str(output/"geoar-screenrecord.mp4"),check=False,timeout=60)
    (output/"logcat.txt").write_bytes(adb("logcat","-d","-t","500",check=False))
print(status,flush=True)
