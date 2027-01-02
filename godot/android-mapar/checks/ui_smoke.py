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
record_started=None;record_events=[]
def event(kind,**fields):
    if record_started is not None:record_events.append({"t":round(time.monotonic()-record_started,3),"kind":kind,**fields})
def mint_pixels():
    # Mint pixels of the 3D arrows in the middle of the camera view, away from the HUD. White or missing models give almost none.
    raw=adb("exec-out","screencap",timeout=15);w,h=int.from_bytes(raw[:4],"little"),int.from_bytes(raw[4:8],"little");px=raw[len(raw)-w*h*4:];n=0
    for y in range(int(h*.35),int(h*.7),2):
        for x in range(int(w*.25),int(w*.75),2):
            r,g,b=px[(y*w+x)*4:(y*w+x)*4+3]
            n+=g>120 and g-r>50 and b>90 and g>b
    return n
def shot(name):
    (out/(name+".png")).write_bytes(adb("exec-out","screencap","-p",timeout=15))
    event("screen",name=name)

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
    # A dump that fails ("could not get idle state") still exits with 0 and leaves the previous file.
    # Remove it first, so an old screen is never read as the current one, and dump again.
    # The software-rendered 3D view can keep the main thread too busy to answer for a while.
    end=time.monotonic()+45
    while time.monotonic()<end:
        said=b""
        try:
            sh("rm","-f","/sdcard/mapar-ui.xml",timeout=5)
            said=sh("uiautomator dump --compressed /sdcard/mapar-ui.xml 2>&1",timeout=15)
            raw=adb("exec-out","cat","/sdcard/mapar-ui.xml",timeout=5)
            found=list(ET.fromstring(raw).iter("node"))
            (out/"latest.xml").write_bytes(raw)
            return found
        except Exception as problem:
            print("screen dump failed:",type(problem).__name__,said.decode(errors="replace").strip()[-160:],flush=True);time.sleep(1)
    return []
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
    if not p and label in ("Kelola perjalanan jauh","Buka rute tersimpan","Hitung ulang"):
        event("swipe",x=270,y=1000,x2=270,y2=760,duration=.3);sh("input","swipe","270","1000","270","760","300");time.sleep(.5);p=find(label,exact)
    if not p:
        if required:raise AssertionError("Missing control: "+label)
        return False
    event("tap",label=label,x=p[0],y=p[1]);sh("input","tap",str(p[0]),str(p[1]));time.sleep(.8);return True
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
xml='<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="theme">light</string><boolean name="walking" value="true"/><boolean name="backgroundNav" value="true"/><boolean name="offlineRouting" value="true"/><string name="roadPackName">Jaringan uji lokal</string><string name="roadPackSource">Fixture sintetis CI</string><string name="favorites">'+sax.escape(json.dumps([{"name":"Favorit uji","lat":-6.6,"lon":106.8}]))+'</string><string name="lastRoute">'+sax.escape(json.dumps(route,ensure_ascii=False))+'</string></map>'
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
# Capture real emulator interactions separately from the test verdict.
# Recording failure does not change the smoke assertions.
rec=None
try:
    sh("settings","put","system","show_touches","1",check=False)
    sh("rm","-f","/sdcard/mapar-smoke.mp4",check=False)
    rec=subprocess.Popen(["adb","shell","screenrecord","--size","540x1170","--bit-rate","2500000","--time-limit","180","/sdcard/mapar-smoke.mp4"],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    record_started=time.monotonic()
    time.sleep(1)
except Exception as e:print("Optional recording:",e,flush=True)
try:
    sh("am","start","-n",pkg+"/.MainActivity");time.sleep(14);gps();shot("01-home-light")
    require("launch",resumed())
    require("home_light",find("Mau ke mana?") is not None)
    # Disable location and exercise independent rehearsal before live navigation.
    sh("cmd","location","set-location-enabled","false",check=False)
    # Manual destination must be independent of device location; it must not calculate a route automatically.
    click("Pilih di peta")
    require("manual_pick_entry",find("Pilih titik tujuan") is not None)
    require("manual_pick_confirmation_disabled",find("Gunakan titik ini",enabled=False) is not None and find("Gunakan titik ini") is None)
    def picked_coordinates():
        return next((n.get("text","") for n in nodes() if re.match(r"^Titik -?\d+\.\d+, -?\d+\.\d+$",n.get("text",""))),"")
    sh("input","tap","260","350");time.sleep(.8)
    first=picked_coordinates()
    require("manual_pick_first_point",bool(first))
    sh("input","tap","350","410");time.sleep(.8)
    second=picked_coordinates()
    require("manual_pick_move",bool(second) and second!=first)
    shot("21-manual-map-pin")
    click("Gunakan titik ini")
    require("manual_pick_confirm",find(second) is not None)
    require("manual_pick_without_gps",find("Hitung rute",enabled=False) is not None and find("Hitung rute") is None)
    click("Pilih di peta")
    sh("input","tap","260","350");time.sleep(.5)
    click("Kembali")
    require("manual_pick_cancel_preserves_destination",find(second) is not None)
    click("Bersihkan tujuan")
    require("manual_pick_return_home",find("Mau ke mana?") is not None)
    require("sandbox_hidden_on_home",find("AR Sandbox") is None)
    click("Pengaturan");click("AR Sandbox");time.sleep(2);shot("18-practice-no-gps")
    require("practice_without_gps",find("SIMULASI · BUKAN NAVIGASI") is not None)
    click("Maju 20 m")
    require("practice_progress",find("9%",exact=False) is not None)
    click("Kamera latihan");time.sleep(4);shot("19-practice-camera")
    require("practice_camera",find("Kembali ke latihan") is not None)
    # The 3D layer must start on this device; a silent fallback to the flat drawing would hide a broken asset.
    log=""
    for _ in range(40):
        log=sh("logcat","-d","-s","MapAR3D:*",check=False).decode(errors="replace")
        if "first frame" in log or "2D fallback" in log:break
        time.sleep(2)
    (out/"ar3d.txt").write_text(log)
    require("ar_3d_started","first frame" in log and "2D fallback" not in log)
    time.sleep(2);count=mint_pixels();shot("19b-practice-3d");print("mint pixels",count,flush=True)
    require("ar_3d_colour",count>=150)
    require("practice_camera_paused",find("Putar") is not None)
    require("practice_camera_label",find("SIMULASI · BUKAN NAVIGASI") is not None)
    require("practice_quest_progress",find("9% simulasi") is not None)
    click("Kembali ke latihan");click("Keluar")
    sh("cmd","location","set-location-enabled","true",check=False);gps()
    if find("Pengaturan Map.AR") is not None:click("Kembali")
    require("practice_return",find("Mau ke mana?") is not None)
    require("practice_no_service","isForeground=true" not in sh("dumpsys","activity","services",pkg).decode(errors="replace"))
    require("exploration_entry",find("Eksplorasi AR") is not None)
    for _ in range(4):
        gps()
        if find("GPS aktif",exact=False) is not None:break
    require("gps_reenabled_after_practice",find("GPS aktif",exact=False) is not None)
    gps();click("Eksplorasi AR");time.sleep(3)
    # AVD may lack a reliable compass; opening discovery is optional on unsupported hardware.
    opened=any(find("Temukan landmark sekitar") is not None for _ in range(3))
    if opened:
        shot("20-exploration-camera")
        require("discovery_filter",find("Filter") is not None)
        click("Filter");require("discovery_categories",find("Landmark") is not None);click("Semua")
        require("discovery_mode_no_service","isForeground=true" not in sh("dumpsys","activity","services",pkg).decode(errors="replace"))
        click("Kembali ke peta");gps()
    else:
        require("discovery_capability_fallback",find("Mau ke mana?") is not None)
    require("relief_default",find("Tampilan peta: Relief") is not None)
    click("Tampilan peta: Relief");time.sleep(3);shot("14-map-3d-light")
    require("3d_mode",find("Tampilan peta: 3D") is not None)
    click("Tampilan peta: 3D");shot("15-map-flat")
    require("flat_mode",find("Tampilan peta: 2D") is not None)
    click("Tampilan peta: 2D");shot("16-map-relief")
    require("relief_mode",find("Tampilan peta: Relief") is not None)
    click("Pengaturan");shot("02-settings-light")
    require("theme_controls",find("Gelap") is not None)
    click("Gelap");time.sleep(14);gps();shot("03-home-dark")
    require("dark_theme_recreation",resumed())
    pref=sh("run-as",pkg,"cat","shared_prefs/geoar.xml").decode("utf-8")
    require("dark_theme_persisted",">dark</string>" in pref)
    click("Tampilan peta: Relief");time.sleep(2);shot("17-map-3d-dark")
    require("dark_3d_mode",find("Tampilan peta: 3D") is not None)
    click("Pengaturan");shot("04-settings-dark");click("Kembali")
    # Tabs: every top-level page is one tap away and the map stays the first one.
    click("Jelajah");shot("28-explore-dark")
    require("tab_explore",find("Tujuan tersimpan") is not None)
    click("Panel penuh");row=find("Favorit uji");require("favourite_listed",row is not None)
    event("swipe",x=row[0]+150,y=row[1],x2=row[0]-150,y2=row[1],duration=.3);sh("input","swipe",str(row[0]+150),str(row[1]),str(row[0]-150),str(row[1]),"300");time.sleep(.6);shot("28b-undo")
    # One dump for both: the bar goes away after a few seconds.
    after=nodes();seen=[n.get("text","") for n in after];undo=next((list(map(int,re.findall(r"\d+",n.get("bounds","")))) for n in after if n.get("text")=="Urungkan"),None)
    require("swipe_deletes","Favorit uji" not in seen and undo is not None)
    event("tap",label="Urungkan",x=(undo[0]+undo[2])//2,y=(undo[1]+undo[3])//2);sh("input","tap",str((undo[0]+undo[2])//2),str((undo[1]+undo[3])//2));time.sleep(.8)
    require("undo_restores",find("Favorit uji") is not None)
    click("Jurnal");shot("29-journal-off")
    require("journal_asks_first",find("Nyalakan jurnal") is not None and find("Target pribadi") is None)
    click("Nyalakan jurnal");time.sleep(1);shot("30-journal-dark")
    require("journal_on",find("Target pribadi") is not None and find("0,0 / 5 km") is not None)
    click("Panel penuh");shot("31-journal-full")
    require("sheet_full",find("Panel setengah") is not None)
    click("Ubah target");click("Tambah Jalan kaki per minggu")
    require("goal_stepper",find("6 km") is not None)
    click("Selesai mengubah target");click("Magenta")
    require("path_colour",find("Magenta, dipilih") is not None and find("0,0 / 6 km") is not None)
    click("Mint");click("Peta")
    require("tab_map",find("Kantor") is not None)
    click("Perjalanan");shot("05-route-library")
    click("Kelola perjalanan jauh");shot("10-journey")
    require("journey_manager",find("Perjalanan jauh") is not None)
    click("Kembali");click("Perjalanan")
    require("legacy_offline_switch_removed", "offlineRouting" not in pref)
    require("offline_pack_hidden",find("Jaringan jalan offline",enabled=False) is None)
    shot("11-online-policy")
    click("Buka rute tersimpan");time.sleep(2);gps();shot("06-route-fixture")
    require("route_loaded",find("Mulai jalan",enabled=False) is not None)
    shot("12-saved-route")
    for _ in range(4):
        gps()
        if find("Mulai jalan") is not None:break
    (out/"location-state.txt").write_bytes(sh("dumpsys","location",check=False))
    require("usable_test_fix",find("Mulai jalan") is not None)
    shot("06-route-fixture");click("Mulai jalan");time.sleep(2);gps();shot("07-navigation")
    # UI tree may be non-idle during camera/map navigation; motion disabled above and GPS injected only once.
    require("navigation_active",find("Akhiri navigasi") is not None)
    svc=sh("dumpsys","activity","services",pkg).decode(errors="replace")
    (out/"background-service.txt").write_text(svc)
    require("foreground_location_service","NavigationService" in svc and "isForeground=true" in svc)
    sh("input","keyevent","HOME");gps();sh("cmd","statusbar","expand-notifications",check=False);time.sleep(2);shot("13-background")
    sh("cmd","statusbar","collapse",check=False);sh("am","start","-n",pkg+"/.MainActivity");gps()
    require("resume_navigation",find("Akhiri navigasi") is not None)
    click("Buka kamera AR");time.sleep(5);shot("08-ar")
    require("ar_entry",any(find("Kembali ke peta") is not None for _ in range(3)))
    require("ar_quest_title",find("Tugu Kujang · rute uji",exact=False) is not None)
    (out/"camera-service.txt").write_bytes(sh("dumpsys","media.camera",check=False))
    click("Kembali ke peta");time.sleep(1);shot("09-back-map")
    require("return_to_map",resumed())
    # Rotation must keep the active route: views are rearranged, the activity is not restarted.
    sh("settings","put","system","accelerometer_rotation","0");sh("settings","put","system","user_rotation","1");time.sleep(3);gps();shot("23-navigation-landscape")
    require("rotation_keeps_navigation",find("Akhiri navigasi") is not None)
    click("Buka kamera AR");time.sleep(4);shot("24-ar-landscape")
    require("ar_landscape",any(find("Kembali ke peta") is not None for _ in range(3)))
    require("ar_landscape_not_blocked",find("posisi potret",exact=False) is None)
    click("Kembali ke peta")
    sh("settings","put","system","user_rotation","0");time.sleep(3)
    require("rotation_back_keeps_navigation",find("Akhiri navigasi") is not None)
    click("Akhiri navigasi",required=False)
    # Re-launch at a tablet-sized dp viewport; practice camera uses the same HUD layout.
    sh("am","force-stop",pkg);sh("wm","size","960x1440");sh("wm","density","240")
    sh("am","start","-n",pkg+"/.MainActivity");time.sleep(8)
    click("Pengaturan");click("AR Sandbox");time.sleep(2)
    click("Kamera latihan");time.sleep(4);shot("22-cyberhud-tablet")
    require("tablet_hud_camera",find("Kembali ke latihan") is not None)
    require("tablet_hud_simulation_label",find("SIMULASI · BUKAN NAVIGASI") is not None)
    require("tablet_hud_play",find("Putar") is not None)
    map_bounds=next((list(map(int,re.findall(r"\d+",n.get("bounds","")))) for n in nodes() if n.get("content-desc")=="Kembali ke latihan"),[])
    require("tablet_hud_touch_target",len(map_bounds)==4 and map_bounds[3]-map_bounds[1]>=72 and map_bounds[2]-map_bounds[0]>=72)
    click("Kembali ke latihan");click("Keluar")
    sh("am","force-stop",pkg);sh("wm","size","1600x1068")
    sh("am","start","-n",pkg+"/.MainActivity");time.sleep(8);gps();shot("25-tablet-landscape-map")
    def bounds(label):
        return next((list(map(int,re.findall(r"\d+",n.get("bounds","")))) for n in nodes() if label in (n.get("text",""),n.get("content-desc",""))),[])
    side=bounds("Perjalanan")
    require("tablet_side_panel",len(side)==4 and side[2]<=560)
    click("Pengaturan");shot("26-tablet-landscape-settings");click("AR Sandbox");time.sleep(2)
    click("Kamera latihan");time.sleep(4);shot("27-tablet-landscape-camera")
    require("tablet_landscape_camera",find("Kembali ke latihan") is not None and find("SIMULASI · BUKAN NAVIGASI") is not None)
    click("Kembali ke latihan");click("Keluar")
    status["fixture_only"]=True
except Exception as e:
    status["error"]=str(e);shot("99-failure");raise
finally:
    (out/"touch-events.json").write_text(json.dumps(record_events,indent=2))
    if rec is not None:
        try:
            sh("pkill","-INT","screenrecord",check=False,timeout=8)
            rec.wait(timeout=12)
            adb("pull","/sdcard/mapar-smoke.mp4",str(out/"emulator-interactions.mp4"),check=False,timeout=35)
        except Exception as e:
            print("Optional recording export:",e,flush=True)
            if rec.poll() is None:rec.terminate()
        sh("settings","put","system","show_touches","0",check=False)
    sh("wm","size","reset",check=False);sh("wm","density","reset",check=False)
    (out/"status.json").write_text(json.dumps(status,indent=2))
    (out/"logcat.txt").write_bytes(adb("logcat","-d","-t","350",check=False))
    print(status,flush=True)
