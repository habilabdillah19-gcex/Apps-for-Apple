class_name DuniaAR
extends Node3D
## Menempatkan semua benda AR di atas rute. Satuan meter, x = timur, z = selatan, lantai di y = 0.
## Aturannya sama dengan Ar3dPlan.java di Map.AR Android.

enum Warna { MINT, MAGENTA, BIRU }

@export var warna_jalur := Warna.MINT:
	set(nilai):
		warna_jalur = nilai
		if is_node_ready():
			_pasang_warna()
## Panah pertama berdiri sejauh ini di depan kaki.
@export var panah_mulai := 3.2
@export var jarak_antar_panah := 2.1
@export var panjang_aliran := 16.8
## Lambang belok muncul bila tikungan lebih dekat dari ini.
@export var jangkauan_belok := 45.0
@export var jangkauan_pin := 65.0

## Lambang belok dikecilkan di layar pendek (HP mendatar) supaya tidak menimpa instruksi.
var skala_lambang := 1.0

const TINGGI_MATA := 1.45
const WARNA_INTI := [Color("52ffc0"), Color("ff6b9d"), Color("5ab8ff")]
const WARNA_TEPI := [Color("a6ffe0"), Color("ffc2d6"), Color("b5dfff")]
const BAHAN_INTI := ["res://bahan/inti.tres", "res://bahan/inti_magenta.tres", "res://bahan/inti_biru.tres"]
const BAHAN_TEPI := ["res://bahan/tepi.tres", "res://bahan/tepi_magenta.tres", "res://bahan/tepi_biru.tres"]
const ADEGAN_PANAH := preload("res://adegan/panah.tscn")
const JUMLAH_TITIK := 22
const RUAS_JALUR := 36
const SISI_JALUR: Array[float] = [-0.82, -0.56, -0.42, -0.415, -0.355, -0.35, 0.0, 0.35, 0.355, 0.415, 0.42, 0.56, 0.82]
const TERANG_JALUR: Array[float] = [0.0, 0.16, 0.36, 1.0, 1.0, 0.42, 0.16, 0.42, 1.0, 1.0, 0.36, 0.16, 0.0]

var _panah: Array[Node3D] = []
var _jalur_dibuat_di := -1000.0
var _acak_titik: Array[Vector4] = []

@onready var lambang: Node3D = $LambangBelok
@onready var pin: Node3D = $PinTujuan
@onready var kaki: Node3D = $LingkarKaki
@onready var _jalur: MeshInstance3D = $JalurCahaya
@onready var _titik: MultiMeshInstance3D = $TitikCahaya


func _ready() -> void:
	# Panah yang memudar di ujung ikut dihitung, jadi satu lebih banyak dari yang terlihat.
	for i in ceili(panjang_aliran / jarak_antar_panah) + 1:
		var p: Node3D = ADEGAN_PANAH.instantiate()
		$Panah.add_child(p)
		_panah.append(p)
	var acak := RandomNumberGenerator.new()
	acak.seed = 3
	for i in JUMLAH_TITIK:
		_acak_titik.append(Vector4(acak.randf() * 20.0, (acak.randf() - 0.5) * 1.5, acak.randf(), 0.007 + 0.012 * acak.randf()))
	_titik.multimesh.instance_count = JUMLAH_TITIK
	_pasang_warna()


func _pasang_warna() -> void:
	var inti: Material = load(BAHAN_INTI[warna_jalur])
	var tepi: Material = load(BAHAN_TEPI[warna_jalur])
	for p in _panah:
		p.warnai(inti, tepi)
	lambang.warnai(inti, tepi)
	kaki.warnai(tepi, load("res://bahan/tepi_amber.tres"))
	_titik.material_override = tepi
	(load("res://bahan/cahaya_jalur.tres") as StandardMaterial3D).albedo_color = WARNA_INTI[warna_jalur]
	_jalur_dibuat_di = -1000.0


func rute_berubah() -> void:
	_jalur_dibuat_di = -1000.0


## Panah terdekat dari kaki pemakai. Pada posisi lemah, panah mulai di luar jangkauan galat GPS.
func perbarui(rute: Rute, progres: float, mata: Vector3, arah_pandang: float, detik: float, berjalan: bool, tiba: bool, galat: float) -> void:
	var baik := galat <= 15.0
	_alirkan_panah(rute, progres, detik, tiba, baik, galat)
	_atur_lambang(rute, progres, mata, detik, tiba)
	_atur_pin(rute, progres, mata, detik, tiba)
	kaki.position = Vector3(mata.x, 0.0, mata.z)
	kaki.atur(baik, arah_pandang)
	_jalur.visible = not berjalan and not tiba and baik and rute.total() - progres > panah_mulai + 3.0
	if _jalur.visible and absf(_jalur_dibuat_di - progres) > 0.02:
		_jalur_dibuat_di = progres
		_buat_jalur(rute, progres + panah_mulai, minf(rute.total(), progres + panah_mulai + panjang_aliran))
	_titik.visible = berjalan and baik
	if _titik.visible:
		_naikkan_titik(rute, progres, detik)


func _alirkan_panah(rute: Rute, progres: float, detik: float, tiba: bool, baik: bool, galat: float) -> void:
	var dekat := panah_mulai if baik else maxf(10.0, galat + 4.0)
	var jauh := dekat + panjang_aliran
	var ujung := rute.total() - 0.8
	var geser := fposmod(detik * 0.5, 1.0) * jarak_antar_panah
	var di := ceilf((progres + dekat - geser) / jarak_antar_panah) * jarak_antar_panah + geser
	for p in _panah:
		var depan := di - progres
		var ukuran := clampf((depan - dekat) / 0.95, 0.0, 1.0) * clampf((jauh - depan) / 1.3, 0.0, 1.0) * clampf((ujung - di) / 1.2, 0.0, 1.0)
		p.visible = not tiba and ukuran > 0.03
		if p.visible:
			var arah := rute.arah(di)
			p.position = Rute.ke_dunia(rute.pada(di))
			p.rotation.y = atan2(-arah.x, arah.y)
			p.scale = Vector3.ONE * ukuran
			p.angkat(0.10 + 0.02 * sin(TAU * (detik * 0.5 - depan / 7.0)))
		di += jarak_antar_panah


func _atur_lambang(rute: Rute, progres: float, mata: Vector3, detik: float, tiba: bool) -> void:
	var berikut := rute.langkah_berikut(progres)
	var sudut: float = berikut["sudut"]
	var sisa: float = berikut["di"] - progres
	lambang.visible = not tiba and not is_nan(sudut) and sudut != 0.0 and sisa > 0.0 and sisa <= jangkauan_belok
	if not lambang.visible:
		return
	var sudut_jalan := Rute.ke_dunia(rute.pada(berikut["di"]))
	var d := Vector3(sudut_jalan.x - mata.x, 0.0, sudut_jalan.z - mata.z)
	var jauh := d.length()
	if jauh < 0.5:
		lambang.visible = false
		return
	# Tidak pernah lebih dekat dari 4,5 m, supaya lambang tidak memenuhi layar di tikungan.
	var tampak := maxf(4.5, jauh)
	var ukuran := skala_lambang * (0.65 + 0.0425 * tampak)
	d /= jauh
	lambang.position = Vector3(mata.x, 0.0, mata.z) + d * tampak + Vector3.UP * (TINGGI_MATA + skala_lambang * (0.15 + 0.12 * tampak))
	lambang.rotation.y = atan2(-d.x, -d.z)
	lambang.scale = Vector3.ONE * ukuran
	lambang.atur(sudut, Rute.teks_jarak(sisa), detik)


func _atur_pin(rute: Rute, progres: float, mata: Vector3, detik: float, tiba: bool) -> void:
	pin.visible = tiba or rute.total() - progres <= jangkauan_pin
	if not pin.visible:
		return
	var tempat := Rute.ke_dunia(rute.tujuan)
	if tiba:
		# Setelah tiba, pin berdiri paling dekat 5 m supaya seluruhnya terlihat.
		var d := Vector3(tempat.x - mata.x, 0.0, tempat.z - mata.z)
		if d.length() < 5.0:
			var arah := rute.arah(rute.total())
			d = d.normalized() if d.length() > 1.0 else Vector3(arah.x, 0.0, -arah.y)
			tempat = Vector3(mata.x, 0.0, mata.z) + d * 5.0
	pin.position = tempat
	pin.atur(mata, tiba, detik)


func _buat_jalur(rute: Rute, dari: float, sampai: float) -> void:
	var inti: Color = WARNA_INTI[warna_jalur]
	var tepi: Color = WARNA_TEPI[warna_jalur]
	var titik := PackedVector2Array()
	for i in RUAS_JALUR:
		titik.append(rute.halus(lerpf(dari, sampai, i / float(RUAS_JALUR - 1)), dari, sampai))
	var posisi := PackedVector3Array()
	var warna := PackedColorArray()
	var urutan := PackedInt32Array()
	var lebar := SISI_JALUR.size()
	for i in RUAS_JALUR:
		var d := (titik[mini(RUAS_JALUR - 1, i + 1)] - titik[maxi(0, i - 1)]).normalized()
		var kanan := Vector2(d.y, -d.x)
		var t := i / float(RUAS_JALUR - 1)
		var pudar := clampf(t * 10.0, 0.0, 1.0) * clampf((1.0 - t) * 5.0, 0.0, 1.0) * (1.0 - 0.5 * t)
		for j in lebar:
			var garis := TERANG_JALUR[j] == 1.0
			posisi.append(Rute.ke_dunia(titik[i] + kanan * SISI_JALUR[j], 0.012 if garis else 0.008))
			var c := tepi if garis else inti
			c.a = TERANG_JALUR[j] * pudar
			warna.append(c)
			if i < RUAS_JALUR - 1 and j < lebar - 1:
				var a := i * lebar + j
				urutan.append_array([a, a + lebar, a + 1, a + 1, a + lebar, a + lebar + 1])
	var data := []
	data.resize(Mesh.ARRAY_MAX)
	data[Mesh.ARRAY_VERTEX] = posisi
	data[Mesh.ARRAY_COLOR] = warna
	data[Mesh.ARRAY_INDEX] = urutan
	var bentuk := ArrayMesh.new()
	bentuk.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, data)
	_jalur.mesh = bentuk


func _naikkan_titik(rute: Rute, progres: float, detik: float) -> void:
	for i in JUMLAH_TITIK:
		var a := _acak_titik[i]
		var di := floorf(progres / 20.0) * 20.0 + a.x
		if di < progres + 3.0:
			di += 20.0
		var naik := fposmod(a.z + detik * 0.35, 1.0)
		var ukuran := a.w * sin(PI * naik) if di < rute.total() else 0.0
		var p := rute.pada(di)
		_titik.multimesh.set_instance_transform(i, Transform3D(Basis.from_scale(Vector3.ONE * maxf(ukuran, 1e-4)), Vector3(p.x + a.y, 0.1 + 1.6 * naik, -p.y)))
