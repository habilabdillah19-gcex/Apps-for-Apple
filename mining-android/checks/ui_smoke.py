"""UI-only smoke checks, not live GNSS or field AR validation."""
import subprocess,sys,time,re,xml.etree.ElementTree as ET
from pathlib import Path
apk=Path(sys.argv[1]);out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
pkg="com.habilabdillah.miningar"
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
def tap(label):
    n=find(label);assert n is not None,label
    a,b,c,d=map(int,re.findall(r"\d+",n.get("bounds","")))
    shell("input","tap",str((a+c)//2),str((b+d)//2));time.sleep(.7)
def edit(text):
    n=next((z for z in nodes() if z.get("class")=="android.widget.EditText"),None);assert n is not None,"EditText"
    a,b,c,d=map(int,re.findall(r"\d+",n.get("bounds","")));shell("input","tap",str((a+c)//2),str((b+d)//2));shell("input","text",text);time.sleep(.5)
def shot(name): (out/(name+".png")).write_bytes(adb("exec-out","screencap","-p"))
adb("install","-r",str(apk),timeout=90)
shell("wm","size","540x1170");shell("wm","density","234")
shell("am","start","-n",pkg+"/.MainActivity");time.sleep(2)
assert find("Mining.AR") is not None;assert find("Zona UTM belum dipilih") is not None
shot("01-home")
tap("GeoTIFF");assert find("Layer GeoTIFF") is not None;assert find("Impor GeoTIFF") is not None;tap("Tutup")
tap("Contoh sintetis");assert find("CONTOH SINTETIS",False) is not None
assert find("EPSG:32750",False) is not None
assert find("AR pratinjau").get("enabled")=="false"
shot("02-pit")
tap("Lapisan");assert find("CREST") is not None and find("TOE") is not None
tap("CREST");tap("Terapkan");shot("03-layer-filter")
tap("3D");assert find("2D") is not None;shot("04-model-3d")
tap("Mesh");tap("Buat TIN dari layer aktif")
assert find("Buat TIN desain") is not None
tap("Layer aktif berasal dari satu permukaan. TIN ini interpolasi, bukan triangulasi breakline terikat.")
tap("Buat");time.sleep(1.5);assert find("TIN interpolasi",False) is not None
shot("04b-tin-preview")
tap("Filter RL");assert find("Filter elevasi RL") is not None;tap("Terapkan");assert find("Filter ",False) is not None;shot("05-elevation")
tap("Perangkat");assert find("Kompatibilitas perangkat") is not None;tap("Tutup")
tap("Pilih zona UTM");assert find("Sistem koordinat desain") is not None;tap("Batal")
tap("Proyek");tap("Simpan proyek");assert find("Simpan proyek offline") is not None;edit("Smoke_Project");tap("Simpan");time.sleep(1.5)
assert find("Smoke_Project · tersimpan",False) is not None;shot("06-project-saved")
shell("am","force-stop",pkg);shell("wm","size","960x1440");shell("wm","density","240")
shell("am","start","-n",pkg+"/.MainActivity");time.sleep(2)
assert find("Smoke_Project · tersimpan",False) is not None;assert find("1/2 layer",False) is not None;assert find("2D") is not None;assert find("TIN interpolasi",False) is not None
assert find("CONTOH SINTETIS",False) is not None;assert find("AR pratinjau").get("enabled")=="false";shot("07-tablet-restored")
shell("wm","size","1440x960");time.sleep(1.5);assert find("CONTOH SINTETIS",False) is not None;shot("08-tablet-landscape")
shell("wm","size","reset");shell("wm","density","reset")
(out/"status.txt").write_text("PASS: launch, synthetic plan, layer filter, 3D toggle, TIN creation and restore, RL filter, compatibility dialog, CRS dialog, project save/restore, persistence of layer and mode, tablet layout and resize. No live AR claimed.")
