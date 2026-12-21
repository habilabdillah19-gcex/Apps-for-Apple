"""Real emulator UI observations, with synthetic location near Bogor station.
Live public-service routing is best effort and recorded separately from app launch.
"""
import json,re,subprocess,sys,time,threading,xml.etree.ElementTree as ET
from pathlib import Path
apk=Path(sys.argv[1]);out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
def adb(*args,check=True,timeout=35):
    p=subprocess.run(["adb",*args],capture_output=True,timeout=timeout)
    if check and p.returncode:raise RuntimeError(p.stderr.decode(errors="replace"))
    return p.stdout
def sh(*args,check=True,timeout=35): return adb("shell",*args,check=check,timeout=timeout)
def shot(name): (out/(name+".png")).write_bytes(adb("exec-out","screencap","-p",timeout=20))
def nodes():
    try:
        sh("rm","-f","/sdcard/geoar-ui.xml",check=False)
        sh("uiautomator","dump","--compressed","/sdcard/geoar-ui.xml",check=False,timeout=13)
        raw=adb("exec-out","cat","/sdcard/geoar-ui.xml",check=False)
        (out/"latest.xml").write_bytes(raw)
        return list(ET.fromstring(raw).iter("node"))
    except Exception:return []
def find(label,exact=True,kind=None):
    for n in nodes():
        if kind and n.get("class")!=kind:continue
        a=n.get("text","");b=n.get("content-desc","")
        match=(label.casefold() in (a.casefold(),b.casefold())) if exact else label.casefold() in (a+" "+b).casefold()
        if match and n.get("enabled")=="true":
            v=re.findall(r"\d+",n.get("bounds",""))
            if len(v)==4:
                x,y,X,Y=map(int,v);return ((x+X)//2,(y+Y)//2)
    return None
def tap(p):sh("input","tap",str(p[0]),str(p[1]));time.sleep(.7)
def click(label,exact=True,attempts=2,kind=None):
    for _ in range(attempts):
        p=find(label,exact,kind)
        if p:tap(p);return True
        time.sleep(1)
    return False
def gps(stop):
    while not stop.is_set():
        try:
            if not pause_gps.is_set():adb("emu","geo","fix","106.7903","-6.5950",timeout=6,check=False)
        except Exception:pass
        stop.wait(2)
status={}
# Once navigating, camera animations and recurring GPS fixes can prevent UIAutomator from becoming idle.
# Screenshots and camera service logs are independent evidence; pause updates for hierarchy reads.
pause_gps=threading.Event()
adb("wait-for-device");sh("wm","size","540x1080");sh("wm","density","240")
sh("settings","put","global","hide_error_dialogs","1",check=False)
sh("settings","put","secure","location_mode","3",check=False)
sh("input","keyevent","82",check=False)
adb("install","-g","-r",str(apk),timeout=120)
stop=threading.Event();threading.Thread(target=gps,args=(stop,),daemon=True).start()
try:
    sh("am","start","-n","com.habilabdillah.geoar/.MainActivity");time.sleep(14);shot("01-home")
    activities=sh("dumpsys","activity","activities").decode(errors="replace")
    status["app_resumed"]=any("com.habilabdillah.geoar" in line for line in activities.splitlines() if "mResumedActivity" in line or "topResumedActivity" in line)
    assert status["app_resumed"],"GeoAR activity was not resumed"
    status["home_tree_visible"]=find("Mau ke mana?") is not None
    if click("Pengaturan",attempts=1):
        time.sleep(1.5);shot("02-settings");status["settings_open"]=find("Pengaturan GeoAR") is not None
        sh("input","keyevent","4");time.sleep(1)
    # Press-and-hold map and search controls are separate from route-panel actions.
    if not click("Cari tempat atau alamat",attempts=1):tap((160,96))
    sh("input","text","Kebun%sRaya%sBogor");time.sleep(1);shot("03-query")
    if not click("Cari",attempts=1):tap((366,95))
    time.sleep(15);shot("04-results")
    status["search_result_button_clicked"]=click("Kebun Raya Bogor",exact=False,attempts=2,kind="android.widget.Button")
    time.sleep(3);shot("05-destination")
    status["destination_panel"]=find("Hitung rute",kind="android.widget.Button") is not None
    if status["search_result_button_clicked"]:assert status["destination_panel"],"Search result did not open destination panel"
    status["walking_selected"]=click("Jalan kaki",attempts=2,kind="android.widget.Button")
    time.sleep(1)
    status["route_action"]=click("Hitung rute",attempts=2,kind="android.widget.Button")
    time.sleep(17);shot("06-route")
    status["route_ready_tree"]=find("Mulai navigasi",kind="android.widget.Button") is not None
    if status["route_ready_tree"]:
        status["navigation_clicked"]=click("Mulai navigasi",attempts=1,kind="android.widget.Button");time.sleep(4);shot("07-navigation")
        pause_gps.set();time.sleep(1.8)
        status["navigation_panel"]=find("Akhiri navigasi",kind="android.widget.Button") is not None
        if status["navigation_clicked"] and status["walking_selected"]:
            p=find("Buka kamera AR",kind="android.widget.Button")
            if p:
                tap(p);status["ar_button_clicked"]=True
            else:
                # 540x1080, 240dpi layout: verified location in the walking navigation screenshot.
                # This fallback records an attempt, not a successful AR assertion.
                tap((270,876));status["ar_button_coordinate_attempt"]=True
            pause_gps.clear()
            time.sleep(7);shot("08-ar")
            cam=sh("dumpsys","media.camera",check=False).decode(errors="replace")
            (out/"camera-service.txt").write_text(cam)
            status["camera_package_seen"]="com.habilabdillah.geoar" in cam
            status["ar_open"]=find("Kembali ke peta",kind="android.widget.Button") is not None
            if status["ar_open"]:status["ar_back"]=click("Kembali ke peta",attempts=1,kind="android.widget.Button")
            else:sh("input","keyevent","4");status["ar_back_key_attempt"]=True
            time.sleep(2);shot("09-back-map")
            activities=sh("dumpsys","activity","activities").decode(errors="replace")
            status["app_resumed_after_ar"]=any("com.habilabdillah.geoar" in line for line in activities.splitlines() if "mResumedActivity" in line or "topResumedActivity" in line)
            assert status["app_resumed_after_ar"],"App not resumed after AR interaction"
            click("Akhiri navigasi",attempts=1)
        if click("Simpan",attempts=1):time.sleep(1);shot("10-save")
except Exception as e:
    status["exception"]=str(e);raise
finally:
    stop.set();(out/"status.json").write_text(json.dumps(status,indent=2))
    (out/"logcat.txt").write_bytes(adb("logcat","-d","-t","400",check=False))
    print(status,flush=True)
