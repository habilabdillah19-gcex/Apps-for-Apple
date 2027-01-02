extends Node3D
## Lapisan AR di dalam aplikasi Map.AR. Aplikasi (Java) menghitung posisi dari GPS, kompas, dan ARCore,
## lalu mengirim daftar benda tiap bingkai; di sini benda itu digambar dengan model dan bahan proyek ini.
## Mengubah model di model/ atau warna di bahan/ langsung mengubah tampilan AR di aplikasi.
##
## Susunan bingkai sama dengan GodotPacket.java: [lapisan, warna jalur, 16 kamera, p0, p5, p8, p9,
## jumlah titik jalur, x z tiap titik, jumlah benda, lalu tiap benda: model, warna, 12 angka letak].

const KEPALA := 22
const PER_BENDA := 14
## Laju gambar saat AR tertutup. Cukup untuk kode iklan, hemat baterai.
const LAJU_DIAM := 10

const INTI := [preload("res://bahan/inti.tres"), preload("res://bahan/inti_amber.tres"), preload("res://bahan/inti_magenta.tres"), preload("res://bahan/inti_biru.tres")]
const TEPI := [preload("res://bahan/tepi.tres"), preload("res://bahan/tepi_amber.tres"), preload("res://bahan/tepi_magenta.tres"), preload("res://bahan/tepi_biru.tres")]
const WARNA_INTI: Array[Color] = [Color("52ffc0"), Color("ffc861"), Color("ff6b9d"), Color("5ab8ff")]
const WARNA_TEPI: Array[Color] = [Color("a6ffe0"), Color("ffe3a6"), Color("ffc2d6"), Color("b5dfff")]
var _cahaya_jalur: StandardMaterial3D = preload("res://bahan/cahaya_jalur.tres")

## Nama benda dari aplikasi -> [file model, nama node di dalamnya, bahan]. Bahan kosong = bahan dari file model.
const BENDA := {
	"path_light": ["panah", "Cahaya", ""], "path_shadow": ["panah", "Bayangan", ""], "path_glass": ["panah", "Kaca", ""],
	"path_core": ["panah", "Inti", "inti"], "path_rim": ["panah", "Tepi", "tepi"],
	"turn_disc": ["lambang_belok", "Piring", ""], "turn_ring": ["lambang_belok", "Cincin", "inti"], "turn_rim": ["lambang_belok", "CincinLuar", "tepi"],
	"turn_left": ["lambang_belok", "Kiri", "tepi"], "turn_right": ["lambang_belok", "Kanan", "tepi"], "turn_up": ["lambang_belok", "Lurus", "tepi"],
	"pin_light": ["pin_tujuan", "Cahaya", ""], "pin_shadow": ["pin_tujuan", "Bayangan", ""], "pin_ring": ["pin_tujuan", "Lingkar1", ""],
	"pin_ring2": ["pin_tujuan", "Lingkar2", ""], "arrive_light": ["pin_tujuan", "CahayaTiba", ""], "arrive_ring": ["pin_tujuan", "LingkarTiba", ""],
	"pin_beam": ["pin_tujuan", "Tiang", ""], "pin_beam2": ["pin_tujuan", "TiangInti", ""], "pin_body": ["pin_tujuan", "Badan", ""], "pin_eye": ["pin_tujuan", "Mata", ""],
	"me_light": ["lingkar_kaki", "Cahaya", ""], "me_ring": ["lingkar_kaki", "Lingkar", "tepi"],
	"me_weak_light": ["lingkar_kaki", "CahayaLemah", ""], "me_weak_ring": ["lingkar_kaki", "LingkarLemah", "tepi"],
}
const HURUF := {",": "Koma", "±": "KurangLebih"}

var _aplikasi: Object
var _nama: PackedStringArray
var _bentuk: Array[Mesh] = []
var _jenis_bahan: PackedStringArray
## Kunci model * 4 + warna -> node yang dipakai ulang.
var _simpanan := {}
var _terpakai := {}
var _jalur_terakhir := PackedFloat32Array()
var _lapisan_siap := -1
var _hitung_siap := 0
var _terbuka := true
var _mulai_bingkai := 0

@onready var kamera: Camera3D = $Kamera
@onready var _wadah: Node3D = $Benda
@onready var _jalur: MeshInstance3D = $Jalur


func _ready() -> void:
	get_viewport().transparent_bg = true
	if Engine.has_singleton("MapAR"):
		pakai(Engine.get_singleton("MapAR"))


func pakai(aplikasi: Object) -> void:
	_aplikasi = aplikasi
	_nama = aplikasi.daftar_mesh()
	_muat_model()


func _process(_delta: float) -> void:
	if _aplikasi == null:
		return
	_beri_jeda()
	gambar(_aplikasi.bingkai())


## GPU yang tertinggal jauh diberi jeda, supaya kamera dan tombol aplikasi tetap menjawab.
func _beri_jeda() -> void:
	var lama := Time.get_ticks_msec() - _mulai_bingkai
	if _terbuka and _mulai_bingkai > 0 and lama > 250:
		OS.delay_msec(mini(2 * lama, 1000))
	_mulai_bingkai = Time.get_ticks_msec()


## Menggambar satu bingkai dari aplikasi. Bingkai kosong berarti layar AR tertutup.
func gambar(b: PackedFloat32Array) -> void:
	_buka(not b.is_empty())
	for kunci in _terpakai:
		_terpakai[kunci] = 0
	var jumlah := 0
	if not b.is_empty():
		jumlah = _isi(b)
	for kunci in _simpanan:
		var node: Array = _simpanan[kunci]
		for i in range(_terpakai[kunci], node.size()):
			node[i].visible = false
	# Aplikasi mengganti gambar 2D dengan gambar ini sesudah bingkai berisi benda benar-benar tampil.
	if jumlah > 0 and _lapisan_siap != int(b[0]):
		_hitung_siap += 1
		if _hitung_siap > 2:
			_hitung_siap = 0
			_lapisan_siap = int(b[0])
			_aplikasi.gambar_siap(_lapisan_siap)


func _buka(nilai: bool) -> void:
	if _terbuka == nilai:
		return
	_terbuka = nilai
	_hitung_siap = 0
	Engine.max_fps = 0 if nilai else LAJU_DIAM
	OS.low_processor_usage_mode = not nilai
	if not nilai:
		_jalur.visible = false


func _isi(b: PackedFloat32Array) -> int:
	var warna := int(b[1])
	_cahaya_jalur.albedo_color = WARNA_INTI[warna]
	if b[18] > 0.0:
		kamera.transform = Transform3D(Vector3(b[2], b[3], b[4]), Vector3(b[6], b[7], b[8]), Vector3(b[10], b[11], b[12]), Vector3(b[14], b[15], b[16]))
		kamera.size = 2.0 * kamera.near / b[19]
		kamera.frustum_offset = Vector2(b[20] * kamera.near / b[18], b[21] * kamera.near / b[19])
	var titik := int(b[KEPALA])
	var di := KEPALA + 1
	_jalur.visible = titik > 1
	if _jalur.visible:
		_buat_jalur(b.slice(di, di + 2 * titik), warna)
	di += 2 * titik
	var jumlah := int(b[di])
	di += 1
	for i in jumlah:
		_letakkan(int(b[di]), int(b[di + 1]), Transform3D(
			Vector3(b[di + 2], b[di + 3], b[di + 4]), Vector3(b[di + 5], b[di + 6], b[di + 7]),
			Vector3(b[di + 8], b[di + 9], b[di + 10]), Vector3(b[di + 11], b[di + 12], b[di + 13])))
		di += PER_BENDA
	return jumlah


func _letakkan(model: int, warna: int, letak: Transform3D) -> void:
	var kunci := model * 4 + warna
	if not _simpanan.has(kunci):
		_simpanan[kunci] = []
		_terpakai[kunci] = 0
	var node: Array = _simpanan[kunci]
	var ke: int = _terpakai[kunci]
	if ke == node.size():
		var baru := MeshInstance3D.new()
		baru.mesh = _bentuk[model]
		baru.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		match _jenis_bahan[model]:
			"inti": baru.material_override = INTI[warna]
			"tepi": baru.material_override = TEPI[warna]
		_wadah.add_child(baru)
		node.append(baru)
	node[ke].transform = letak
	node[ke].visible = true
	_terpakai[kunci] = ke + 1


func _muat_model() -> void:
	var file := {}
	_bentuk.clear()
	_jenis_bahan.clear()
	for nama in _nama:
		if nama == "mote":
			var bola := SphereMesh.new()
			bola.radius = 1.0
			bola.height = 2.0
			bola.radial_segments = 8
			bola.rings = 4
			_bentuk.append(bola)
			_jenis_bahan.append("tepi")
			continue
		var asal: Array
		if BENDA.has(nama):
			asal = BENDA[nama]
		else:
			# Angka: "g7_face" -> node "Huruf7".
			var tanda := nama.substr(1, 1)
			asal = ["angka", "Huruf" + HURUF.get(tanda, tanda), "tepi"]
		if not file.has(asal[0]):
			file[asal[0]] = (load("res://model/%s.glb" % asal[0]) as PackedScene).instantiate()
		var node: MeshInstance3D = file[asal[0]].get_node(asal[1])
		_bentuk.append(node.mesh)
		_jenis_bahan.append(asal[2])
	for adegan: Node in file.values():
		adegan.free()


## Pita cahaya di tanah saat pemakai berhenti.
func _buat_jalur(titik: PackedFloat32Array, warna: int) -> void:
	if titik == _jalur_terakhir:
		return
	_jalur_terakhir = titik
	var n := titik.size() / 2
	var sisi := DuniaAR.SISI_JALUR
	var terang := DuniaAR.TERANG_JALUR
	var lebar := sisi.size()
	var posisi := PackedVector3Array()
	var cat := PackedColorArray()
	var urutan := PackedInt32Array()
	for i in n:
		var a := maxi(0, i - 1)
		var c := mini(n - 1, i + 1)
		var d := Vector2(titik[2 * c] - titik[2 * a], titik[2 * c + 1] - titik[2 * a + 1]).normalized()
		var t := i / float(n - 1)
		var pudar := clampf(t * 10.0, 0.0, 1.0) * clampf((1.0 - t) * 5.0, 0.0, 1.0) * (1.0 - 0.5 * t)
		for j in lebar:
			var garis := terang[j] == 1.0
			posisi.append(Vector3(titik[2 * i] - d.y * sisi[j], 0.012 if garis else 0.008, titik[2 * i + 1] + d.x * sisi[j]))
			var isi := WARNA_TEPI[warna] if garis else WARNA_INTI[warna]
			isi.a = terang[j] * pudar
			cat.append(isi)
			if i < n - 1 and j < lebar - 1:
				var s := i * lebar + j
				urutan.append_array([s, s + lebar, s + 1, s + 1, s + lebar, s + lebar + 1])
	var data := []
	data.resize(Mesh.ARRAY_MAX)
	data[Mesh.ARRAY_VERTEX] = posisi
	data[Mesh.ARRAY_COLOR] = cat
	data[Mesh.ARRAY_INDEX] = urutan
	var bentuk := ArrayMesh.new()
	bentuk.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, data)
	_jalur.mesh = bentuk
