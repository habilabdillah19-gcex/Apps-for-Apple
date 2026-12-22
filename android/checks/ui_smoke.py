"""Deterministic UI checks with explicitly synthetic location and saved GeoJSON.
No dependence on public routing/geocoding services for core smoke assertions.
Android emulator uses Galaxy S26 display proportions, not Samsung firmware/hardware.
"""
import json,re,subprocess,sys,time,xml.etree.ElementTree as ET,xml.sax.saxutils as sax
from pathlib import Path
apk=Path(sys.argv[1]);out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
pkg="com.habilabdillah.geoar"
def adb(*args,check=True,timeout=25,input=None):
    p=subprocess.run(["adb",*args],input=input,capture_output=True,timeout=timeout)
    if check and p.returncode:raise RuntimeError(p.stderr.decode(errors="replace"))
    return p.stdout
def sh(*args,check=True,timeout=25):return adb("shell",*args,check=check,timeout=timeout)
def shot(name): (out/(name+".png")).write_bytes(adb("exec-out","screencap","-p",timeout=15))
gps_seq=0
def gps():
    # Explicit Android test provider yields a fresh location with accuracy and monotonic time.
    # Emulator console geo fix sometimes reports no usable accuracy or goes stale.
    global gps_seq
    gps_seq+=1
    lon=106.80380+(gps_seq%2)*.000018
    # API 34 test provider takes real elapsedRealtimeNanos on the device.
    # Never relax the application age/accuracy filter merely for CI.
    sh("cmd","location","providers","set-test-provider-location","gps","--location",f"-6.60125,{lon}","--accuracy","8",check=False,timeout=5)
    time.sleep(1)

def nodes():
    try:
        sh("uiautomator","dump","--compressed","/sdcard/mapar-ui.xml",timeout=9)
        raw=adb("exec-out","cat","/sdcard/mapar-ui.xml",timeout=5)
        (out/"latest.xml").write_bytes(raw)
        return list(ET.fromstring(raw).iter("node"))
    except Exception:return []
def find(label,exact=True,enabled=True):
    for n in nodes():
        text=n.get("text","");desc=n.get("content-desc","")
        if (label.casefold() in (text.casefold(),desc.casefold()) if exact else label.casefold() in (text+" "+desc).casefold()) and (not enabled or n.get("enabled")=="true"):
            v=re.findall(r"\d+",n.get("bounds",""))
            if len(v)==4:
                x,y,X,Y=map(int,v)
                if X>x and Y>y:return ((x+X)//2,(y+Y)//2)
    return None
def click(label,exact=True,required=True):
    p=find(label,exact) or find(label,exact)
    if not p and label in ("Kelola perjalanan jauh","Jaringan jalan offline","Buka rute tersimpan","Hitung ulang","Gunakan routing offline"):
        sh("input","swipe","270","1000","270","760","300");time.sleep(.5);p=find(label,exact)
    if not p:
        if required:raise AssertionError("Missing control: "+label)
        return False
    sh("input","tap",str(p[0]),str(p[1]));time.sleep(.8);return True
def resumed():
    raw=sh("dumpsys","activity","activities").decode(errors="replace")
    return any(pkg in line for line in raw.splitlines() if "mResumedActivity" in line or "topResumedActivity" in line)
def require(name,test):
    status[name]=bool(test)
    print(name,status[name],flush=True)
    assert test,name
status={}
adb("wait-for-device")
sh("wm","size","540x1170");sh("wm","density","234")
for setting in ("window_animation_scale","transition_animation_scale","animator_duration_scale"):sh("settings","put","global",setting,"0")
sh("settings","put","global","hide_error_dialogs","1",check=False)
sh("settings","put","secure","location_mode","3",check=False)
sh("input","keyevent","82",check=False)
sh("appops","set","com.android.shell","android:mock_location","allow",check=False)
sh("cmd","location","providers","add-test-provider","gps","--requiresSatellite","--accuracy","1",check=True)
sh("cmd","location","providers","set-test-provider-enabled","gps","true",check=True)

adb("install","-g","-r",str(apk),timeout=120)
# Seed only a test fixture through run-as on the debug emulator. No test privilege in production source.
# Synthetic walking path with the first point at the emulator location, not represented as verified routing.
coords=[[106.80380,-6.60125],[106.80410,-6.60125],[106.80437,-6.60124],[106.80455,-6.60117],[106.80480,-6.60117],[106.80510,-6.60125],[106.80535,-6.60129]]
route={"type":"Feature","properties":{"name":"Tugu Kujang · rute uji","mapar":1,"destination":{"name":"Tugu Kujang · rute uji","lat":coords[-1][1],"lon":coords[-1][0]},"walking":True,"imported":True,"km":.17,"seconds":145,"steps":[{"index":0,"instruction":"Ikuti jalur uji","length":0},{"index":2,"instruction":"Belok kanan","length":100},{"index":6,"instruction":"Menuju akhir jalur","length":135}]},"geometry":{"type":"LineString","coordinates":coords}}
xml='<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="theme">light</string><boolean name="walking" value="true"/><boolean name="backgroundNav" value="true"/><string name="roadPackName">Jaringan uji lokal</string><string name="roadPackSource">Fixture sintetis CI</string><string name="lastRoute">'+sax.escape(json.dumps(route,ensure_ascii=False))+'</string></map>'
tmp=out/"fixture-prefs.xml";tmp.write_text(xml)
adb("shell","-T",f"run-as {pkg} sh -c 'mkdir -p shared_prefs && cat > shared_prefs/geoar.xml'",input=xml.encode("utf-8"))
# Seed a test-only itinerary and offline road network, not production map data.
def seed(path, obj):
    adb("shell","-T",f"run-as {pkg} sh -c 'mkdir -p files/journey-v1 && cat > files/{path}'",input=json.dumps(obj).encode())
seed("journey-v1/leg-0.geojson",route)
seed("journey-v1/journey.json",{"format":"mapar-journey-1","walking":True,"active":0,"epoch":1,"stops":[route["properties"]["destination"],{"name":"Titik singgah uji 2","lat":-6.600,"lon":106.806}],"legs":[[.17,145],[0,0]],"origin":{"name":"Lokasi awal uji","lat":coords[0][1],"lon":coords[0][0]}})
seed("roadpack.json",{"format":"mapar-roadpack-1","directed":True,"name":"Jaringan uji lokal","source":"fixture sintetis CI","date":"2026-12-22","nodes":coords,"edges":[[i,i+1,3,25,False,False] for i in range(len(coords)-1)],"forbiddenTurns":[]})
sh("pm","grant",pkg,"android.permission.POST_NOTIFICATIONS",check=False)
gps()
try:
    sh("am","start","-n",pkg+"/.MainActivity");time.sleep(14);gps();shot("01-home-light")
    require("launch",resumed())
    require("home_light",find("Mau ke mana?") is not None)
    click("Pengaturan");shot("02-settings-light")
    require("theme_controls",find("Gelap") is not None)
    click("Gelap");time.sleep(14);gps();shot("03-home-dark")
    require("dark_theme_recreation",resumed())
    pref=sh("run-as",pkg,"cat","shared_prefs/geoar.xml").decode("utf-8")
    require("dark_theme_persisted",">dark</string>" in pref)
    click("Pengaturan");shot("04-settings-dark");click("Kembali")
    click("Rute & perjalanan");shot("05-route-library")
    click("Kelola perjalanan jauh");shot("10-journey")
    require("journey_manager",find("Perjalanan jauh") is not None)
    click("Kembali");click("Rute & perjalanan")
    click("Jaringan jalan offline");shot("11-roadpack")
    require("offline_pack_available",find("Jaringan uji lokal") is not None)
    click("Gunakan routing offline");shot("11-roadpack");click("Kembali");click("Kembali");click("Rute & perjalanan")
    click("Buka rute tersimpan");time.sleep(2);gps();shot("06-route-fixture")
    require("route_loaded",find("Mulai navigasi",enabled=False) is not None)
    click("Hitung ulang");time.sleep(3);gps()
    require("offline_route_calculated",find("Mulai navigasi",enabled=False) is not None and find("Hitung ulang",enabled=False) is not None)
    shot("12-offline-route")
    for _ in range(4):
        gps()
        if find("Mulai navigasi") is not None:break
    (out/"location-state.txt").write_bytes(sh("dumpsys","location",check=False))
    require("usable_test_fix",find("Mulai navigasi") is not None)
    shot("06-route-fixture");click("Mulai navigasi");time.sleep(2);gps();shot("07-navigation")
    # UI tree may be non-idle during camera/map navigation; motion disabled above and GPS injected only once.
    require("navigation_active",find("Akhiri navigasi") is not None)
    svc=sh("dumpsys","activity","services",pkg).decode(errors="replace")
    (out/"background-service.txt").write_text(svc)
    require("foreground_location_service","NavigationService" in svc and "isForeground=true" in svc)
    sh("input","keyevent","HOME");gps();sh("cmd","statusbar","expand-notifications",check=False);time.sleep(2);shot("13-background")
    sh("cmd","statusbar","collapse",check=False);sh("am","start","-n",pkg+"/.MainActivity");gps()
    require("resume_navigation",find("Akhiri navigasi") is not None)
    click("Buka kamera AR");time.sleep(5);shot("08-ar")
    require("ar_entry",find("Kembali ke peta") is not None)
    (out/"camera-service.txt").write_bytes(sh("dumpsys","media.camera",check=False))
    click("Kembali ke peta");time.sleep(1);shot("09-back-map")
    require("return_to_map",resumed())
    click("Akhiri navigasi",required=False)
    status["fixture_only"]=True
except Exception as e:
    status["error"]=str(e);shot("99-failure");raise
finally:
    (out/"status.json").write_text(json.dumps(status,indent=2))
    (out/"logcat.txt").write_bytes(adb("logcat","-d","-t","350",check=False))
    print(status,flush=True)
