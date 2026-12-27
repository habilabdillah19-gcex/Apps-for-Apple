"""UI-only smoke checks, not live GNSS or field AR validation."""
import subprocess,sys,time,re,math,xml.etree.ElementTree as ET
from pathlib import Path
apk=Path(sys.argv[1]);out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
pkg="com.habilabdillah.miningar.alpha15"
def adb(*a,check=True,timeout=30):
    p=subprocess.run(["adb",*a],capture_output=True,timeout=timeout)
    if check and p.returncode:raise RuntimeError(p.stderr.decode(errors="replace"))
    return p.stdout
def shell(*a):return adb("shell",*a)
def nodes():
    shell("uiautomator","dump","/sdcard/mining-ui.xml")
    return list(ET.fromstring(adb("exec-out","cat","/sdcard/mining-ui.xml")).iter("node"))
def find(label,exact=True):
    for n in nodes():
        t=n.get("text","")
        if (t.casefold()==label.casefold() if exact else label.casefold() in t.casefold()):return n
    return None
def find_desc(label):
    return next((n for n in nodes() if n.get("content-desc")==label),None)
def bounds(n):
    assert n is not None
    return list(map(int,re.findall(r"\d+",n.get("bounds",""))))
def hit(n):
    a,b,c,d=bounds(n)
    shell("input","tap",str((a+c)//2),str((b+d)//2));time.sleep(.7)
def tap(label):
    n=find(label);assert n is not None,label
    hit(n)
def tap_desc(label):
    n=find_desc(label);assert n is not None,label
    hit(n)
def edit(text):
    n=next((z for z in nodes() if z.get("class")=="android.widget.EditText"),None);assert n is not None,"EditText"
    a,b,c,d=map(int,re.findall(r"\d+",n.get("bounds","")));shell("input","tap",str((a+c)//2),str((b+d)//2));shell("input","text",text);time.sleep(.5)
def shot(name): (out/(name+".png")).write_bytes(adb("exec-out","screencap","-p"))
adb("install","-r",str(apk),timeout=90)
shell("wm","size","540x1170");shell("wm","density","234")
shell("am","start","-n",pkg+"/com.habilabdillah.miningar.MainActivity");time.sleep(2)
assert find("Mining.AR") is not None;assert find("Zona UTM belum dipilih") is not None
shot("01-home")
tap("GeoTIFF");assert find("Layer GeoTIFF") is not None;assert find("Impor GeoTIFF") is not None;tap("Tutup")
tap("Data");tap("Contoh sintetis");assert find("CONTOH SINTETIS",False) is not None
assert find("EPSG:32750",False) is not None
assert find_desc("AR pratinjau").get("enabled")=="false"
shot("02-pit")
# Select a known interpolated point on the synthetic outer ring, without importing site data.
tap("Fit")
n=find_desc("Denah UTM 2D / model string 3D");a,b,c,d=bounds(n)
pts=[(r*(1+.12*math.sin(3*t))*math.cos(t),.72*r*(1+.12*math.sin(3*t))*math.sin(t)) for r in [110,94,78,62,46] for t in [2*math.pi*i/18 for i in range(18)]]
xs,ys=zip(*pts);ce=(min(xs)+max(xs))/2;cn=(min(ys)+max(ys))/2;density=234/160
scale=min((c-a-54*density)/(max(xs)-min(xs)),(d-b-64*density)/(max(ys)-min(ys)))
shell("input","tap",str(round((a+c)/2+(110-ce)*scale)),str(round((b+d)/2+cn*scale)));time.sleep(.7)
assert find("Info") is not None and find("Warna") is not None
shot("02b-selection")
tap("Info");assert find("Objek desain") is not None;assert find("Titik interpolasi",False) is not None;tap("Tutup")
tap_desc("Batal pilih objek")
tap("Lapisan");assert find("CREST") is not None and find("TOE") is not None
tap("CREST");tap("Terapkan");shot("03-layer-filter")
tap("3D");assert find("3D").get("selected")=="true";shot("04-model-3d")
tap("Mesh");tap("Buat TIN dari layer aktif")
assert find("Buat TIN desain") is not None
tap("Layer aktif berasal dari satu permukaan. TIN ini interpolasi, bukan triangulasi breakline terikat.")
tap("Buat");time.sleep(1.5);assert find("TIN interpolasi",False) is not None
shot("04b-tin-preview")
tap("Filter RL");assert find("Filter elevasi RL") is not None;tap("Terapkan");assert find("Filter ",False) is not None;shot("05-elevation")
tap_desc("Pengaturan");shot("05b-settings");tap("Perangkat")
for attempt in range(12):
    if find("Kompatibilitas perangkat") is not None:break
    time.sleep(1)
assert find("Kompatibilitas perangkat") is not None
assert find("OpenCV: uji native PASS",False) is not None,"OpenCV JNI or algorithm smoke check failed"
shot("05c-vision-selftest");tap("Tutup")
tap("Data");tap("Pilih zona UTM");assert find("Sistem koordinat desain") is not None;tap("Batal")
tap("Proyek");tap("Simpan proyek");assert find("Simpan proyek offline") is not None;edit("Smoke_Project");tap("Simpan");time.sleep(1.5)
assert find("Smoke_Project · tersimpan",False) is not None;shot("06-project-saved")
# Theme changes must preserve the loaded project and selected mode.
tap_desc("Pengaturan");tap("Tema · gunakan gelap");time.sleep(.7)
assert find("Smoke_Project · tersimpan",False) is not None and find("3D").get("selected")=="true"
shot("06b-dark-mode")
shell("am","force-stop",pkg);shell("wm","size","960x1440");shell("wm","density","240")
shell("am","start","-n",pkg+"/com.habilabdillah.miningar.MainActivity");time.sleep(2)
assert find("Smoke_Project · tersimpan",False) is not None;assert find("1/2 layer",False) is not None;assert find("3D").get("selected")=="true";assert find("TIN interpolasi",False) is not None
assert find("CONTOH SINTETIS",False) is not None;assert find_desc("AR pratinjau").get("enabled")=="false";shot("07-tablet-restored")
tap_desc("Pengaturan");assert find("Tema · gunakan terang") is not None;tap("Tema · gunakan terang")
assert find("Smoke_Project · tersimpan",False) is not None
shell("wm","size","1440x960");time.sleep(1.5);assert find("CONTOH SINTETIS",False) is not None;assert find("Lapisan") is not None;assert find("CREST") is not None;shot("08-tablet-landscape")
# Install the fictional, georeferenced screenshot fixture in private test-app storage only.
# No customer design, no GNSS or live AR involved.
fixture=Path(sys.argv[3])
shell("run-as",pkg,"mkdir","-p","files/projects")
p=subprocess.run(["adb","shell","-T",f"run-as {pkg} sh -c 'cat > files/projects/Pit_Orthophoto_Contoh.marp'"],input=fixture.read_bytes(),capture_output=True,timeout=30)
assert p.returncode==0,p.stderr.decode(errors="replace")
shell("wm","size","540x1170");shell("wm","density","234");time.sleep(1.5)
tap("Proyek");shot("08b-projects");tap("Buka proyek");assert find_desc("Cari proyek") is not None;shot("08c-project-search");tap("Pit_Orthophoto_Contoh");time.sleep(1.5)
assert find("Pit_Orthophoto_Contoh · tersimpan",False) is not None
assert find("Peta").get("selected")=="true"
shot("09-orthophoto-map")
def digitize(points):
    a,b,c,d=bounds(find_desc("Denah UTM 2D / model string 3D"))
    for x,y in points:
        shell("input","tap",str(round(a+(c-a)*x)),str(round((b+d)/2+(c-a)*(y-.5))));time.sleep(.25)
def replace_edit(text):
    n=next((z for z in nodes() if z.get("class")=="android.widget.EditText"),None);assert n is not None
    hit(n);shell("input","keyevent","KEYCODE_MOVE_END")
    prev=n.get("text","")
    if prev:shell("input","keyevent",*(["67"]*len(prev)))
    shell("input","text",text);time.sleep(.4)
tap_desc("Ukur");tap("Garis · jarak horizontal")
assert find("Simpan hasil").get("enabled")=="false"
digitize([(0.16,0.30),(0.38,0.19),(0.68,0.24),(0.82,0.36)])
assert find("Garis · 4 titik",False) is not None;assert find("Lapisan") is None and find("Peta") is None
tap("Urung");assert find("Garis · 3 titik",False) is not None
digitize([(0.82,0.36)])
shot("10-digitasi-garis")
tap("Simpan hasil");replace_edit("Jalur%sinspeksi");tap("Simpan");time.sleep(1.7)
assert find("Pit_Orthophoto_Contoh · tersimpan",False) is not None
tap_desc("Ukur");tap("Poligon · luas dan keliling")
digitize([(0.31,0.45),(0.65,0.43),(0.73,0.65),(0.52,0.76),(0.29,0.64)])
assert find("Poligon · 5 titik",False) is not None;assert find("Simpan hasil").get("enabled")=="true"
shot("11-digitasi-poligon")
tap("Simpan hasil");replace_edit("Area%spit");tap("Simpan");time.sleep(1.7)
assert find("Pit_Orthophoto_Contoh · tersimpan",False) is not None
shot("12-hasil-peta")
tap_desc("Hasil digitasi");assert find("Jalur inspeksi") is not None and find("Area pit") is not None;shot("13-daftar-hasil");tap("Tutup")
# Verify reload, visibility and delete persist, and dark mode does not remove the objects.
shell("am","force-stop",pkg);shell("am","start","-n",pkg+"/com.habilabdillah.miningar.MainActivity");time.sleep(2)
tap_desc("Hasil digitasi");assert find("Jalur inspeksi") is not None and find("Area pit") is not None
tap_desc("Kelola Area pit");shot("13b-result-menu");tap("Detail pengukuran");assert find("Jarak/luas horizontal",False) is not None;tap("Tutup")
tap_desc("Hasil digitasi");tap_desc("Kelola Jalur inspeksi");tap("Sembunyikan");time.sleep(1.7)
tap_desc("Hasil digitasi");assert find("tersembunyi",False) is not None;tap_desc("Kelola Jalur inspeksi");tap("Tampilkan");time.sleep(1.7)
tap_desc("Pengaturan");tap("Tema · gunakan gelap");shot("14-dark-measurement")
tap_desc("Pengaturan");tap("Tema · gunakan terang")
shell("wm","size","1440x960");shell("wm","density","240");time.sleep(1.5);shot("15-tablet-measurement")
# Tablet and phone widths: no action may absorb all remaining space.
def check_toolbar(density):
    snapshot=nodes()
    for label,max_dp in [("Perkecil",48),("Perbesar",48),("Ukur",96),("Hasil digitasi",96)]:
        node=next((n for n in snapshot if n.get("content-desc")==label),None)
        x0,y0,x1,y1=bounds(node)
        assert 48*density-2<=x1-x0<=max_dp*density+2,(label,"width",x1-x0)
        assert 48*density-2<=y1-y0<=48*density+2,(label,"height",y1-y0)
check_toolbar(240/160)
shell("wm","size","480x960");shell("wm","density","240");time.sleep(1.5)
check_toolbar(240/160);shot("16-compact-phone-measurement")
# Confirm 2D location is explicitly available on the georeferenced project.
assert find_desc("Lokasi saya") is not None
assert find("Lokasi belum diizinkan",False) is not None
shell("pm","grant",pkg,"android.permission.ACCESS_COARSE_LOCATION")
shell("pm","grant",pkg,"android.permission.ACCESS_FINE_LOCATION")
shell("am","force-stop",pkg);shell("am","start","-n",pkg+"/com.habilabdillah.miningar.MainActivity");time.sleep(2)
# Emulator coordinates are simulated, selected to coincide with the fictional fixture.
for _ in range(3):
    adb("emu","geo","fix","117.0","-8.1427");time.sleep(1.3)
tap_desc("Lokasi saya");time.sleep(1)
assert find("Lokasi",False) is not None
shot("17-location-emulator")
# Test new CRS options without changing the project.
shell("wm","size","960x1440");time.sleep(1);tap_desc("Pengaturan");tap("CRS sumber desain");assert find("Global · WGS84 lat/lon (EPSG:4326)") is not None
assert find("Lokal tambang · kalibrasi A/B/C") is not None;tap("Batal")
shell("am","force-stop",pkg);shell("am","start","-n",pkg+"/com.habilabdillah.miningar.MainActivity");time.sleep(2)
tap("Proyek");tap("Uji AdMob");time.sleep(1);assert find("Muat iklan uji melalui internet") is not None;shot("admob-test");tap("Kembali");time.sleep(1)
tap("Proyek");tap("Studio Godot");time.sleep(12);shot("studio-godot")
logs=adb("logcat","-d","-t","1500").decode(errors="replace")
(out/"studio-log.txt").write_text("\n".join(s for s in logs.splitlines() if "godot" in s.lower() or "MINING_STUDIO_READY" in s or "AndroidRuntime" in s))
assert "MINING_STUDIO_READY " in logs,"Godot startup missing"
assert "MINING_FRAME_VISIBLE" in logs and "CanvasShaderGLES3: Program linking failed" not in logs,"Studio canvas did not render"
if "SwiftShader Device" in logs: assert "MINING_SOFTWARE_FRAME" in logs,"Software presentation missing"
assert (out/"studio-godot.png").stat().st_size>32000,"Unexpectedly empty Studio screenshot"
shell("wm","size","reset");shell("wm","density","reset")
(out/"status.txt").write_text("PASS: launch, data navigation, synthetic plan, contextual string selection, layer filter bottom sheet, 3D toggle, TIN creation and restore, RL filter, compatibility dialog, CRS dialog, project save/restore, dark/light theme and persistence, tablet sidebar and resize. Measurement focus mode (navigation hidden), undo, naming, saving, reload, visibility, details, native task panels, project search, orthophoto and light/dark screenshot. No live AR claimed.")
