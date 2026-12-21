"""Capture real app screenshots using a lightweight emulator, without repeated UI dumps."""
import json, re, subprocess, sys, time, threading, xml.etree.ElementTree as ET
from pathlib import Path
apk=Path(sys.argv[1]); out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
def adb(*args,check=True,timeout=40):
    p=subprocess.run(["adb",*args],capture_output=True,timeout=timeout)
    if check and p.returncode:raise RuntimeError(p.stderr.decode(errors="replace"))
    return p.stdout
def sh(*args,check=True,timeout=40):return adb("shell",*args,check=check,timeout=timeout)
def tap(x,y):sh("input","tap",str(x),str(y));time.sleep(.6)
def shot(name):
    p=out/(name+".png");p.write_bytes(adb("exec-out","screencap","-p",timeout=25));print("Captured",name,flush=True)
def nodes():
    try:
        sh("uiautomator","dump","/sdcard/ui.xml",check=False,timeout=14)
        return list(ET.fromstring(adb("exec-out","cat","/sdcard/ui.xml",check=False)).iter("node"))
    except Exception:return []
def click_text(text,exact=False):
    for n in nodes():
        label=n.get("text","");enabled=n.get("enabled")=="true"
        if enabled and ((label.casefold()==text.casefold()) if exact else (text.casefold() in label.casefold())):
            a=re.findall(r"\d+",n.get("bounds",""))
            if len(a)==4:
                x,y,X,Y=map(int,a);tap((x+X)//2,(y+Y)//2);return True
    return False
def screen(name,secs=1):
    time.sleep(secs);shot(name)
def gps(stop):
    while not stop.is_set():
        try:adb("emu","geo","fix","106.7903","-6.5950",check=False,timeout=6)
        except Exception:pass
        stop.wait(2)
adb("wait-for-device")
sh("wm","size","540x1080");sh("wm","density","240")
sh("settings","put","global","hide_error_dialogs","1",check=False)
sh("settings","put","system","show_touches","1",check=False)
sh("settings","put","secure","location_mode","3",check=False)
sh("input","keyevent","82",check=False)
adb("install","-g","-r",str(apk),timeout=120)
stop=threading.Event();threading.Thread(target=gps,args=(stop,),daemon=True).start()
time.sleep(3)
sh("am","start","-n","com.habilabdillah.geoar/.MainActivity");screen("01-launch",3)
screen("02-map",10)
status={}
try:
    status["gps_ready"]=any("GPS aktif" in n.get("text","") for n in nodes())
    print("GPS status",status,flush=True)
    if not status["gps_ready"]:
        sh("am","start","-n","com.habilabdillah.geoar/.MainActivity");screen("02-map",7)
    tap(170,153);sh("input","text","Kebun%sRaya%sBogor");screen("03-query",2)
    tap(456,153);screen("03-search",14)
    selected=click_text("Kebun Raya Bogor")
    status["search_success"]=selected
    if not selected:
        sh("input","keyevent","4",check=False);time.sleep(1);sh("am","start","-n","com.habilabdillah.geoar/.MainActivity")
        time.sleep(2);sh("input","swipe","360","440","360","440","1100");time.sleep(2)
    screen("04-destination",4)
    status["route_tapped"]=click_text("Hitung rute",exact=True)
    if not status["route_tapped"]:tap(95,905)
    screen("05-route",15)
    status["route_success"]=click_text("Petunjuk",exact=True)
    if status["route_success"]:
        screen("06-steps",3);click_text("Tutup",exact=True);screen("05-route",2)
        status["navigation_started"]=click_text("Mulai navigasi",exact=True)
        screen("07-navigation",4);click_text("Akhiri navigasi",exact=True)
    click_text("Simpan",exact=True);screen("08-save",2);click_text("Tambah / hapus favorit")
    click_text("Tujuan tersimpan",exact=True);screen("08-favorites",2)
finally:
    stop.set()
    (out/"status.json").write_text(json.dumps(status))
    (out/"logcat.txt").write_bytes(adb("logcat","-d","-t","500",check=False))
print(status,flush=True)
