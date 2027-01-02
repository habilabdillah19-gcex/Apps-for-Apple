class_name JalanSimulasi
extends Node3D
## Kota malam sederhana di sekitar rute, dibuat dari kode. Hanya untuk mencoba AR tanpa kamera.

@export var lebar_trotoar := 3.4
@export var lebar_jalan := 7.0
## Jarak dari garis rute ke tengah jalan mobil, di sisi kiri pejalan.
@export var geser_jalan := 5.6
@export var acak := 11

const LANTAI := -0.02
const BAHAN_JALAN := preload("res://bahan/kota_aspal.tres")
const BAHAN_TROTOAR := preload("res://bahan/kota_trotoar.tres")
const BAHAN_GEDUNG := preload("res://bahan/kota_gedung.tres")
const BAHAN_GARIS := preload("res://bahan/kota_garis.tres")
const BAHAN_DAUN := preload("res://bahan/kota_daun.tres")
const BAHAN_BATANG := preload("res://bahan/kota_batang.tres")
const BAHAN_LAMPU := preload("res://bahan/kota_lampu.tres")
const BAHAN_NEON := preload("res://bahan/kota_neon.tres")

var _rng := RandomNumberGenerator.new()
var _tepi := PackedVector2Array()
var _tengah := PackedVector2Array()


func bangun(rute: Rute) -> void:
	for anak in get_children():
		anak.queue_free()
	_rng.seed = acak
	_tepi.clear()
	_tengah.clear()
	# Rute panjang dipotong supaya kota tetap ringan.
	var ujung := minf(rute.total(), 1500.0)
	var di := -20.0
	while di <= ujung + 24.0:
		var arah := rute.arah(clampf(di, 0.0, ujung))
		var p := rute.pada(clampf(di, 0.0, ujung)) + arah * (minf(di, 0.0) + maxf(0.0, di - ujung))
		_tepi.append(p)
		_tengah.append(p + Vector2(-arah.y, arah.x) * geser_jalan)
		di += 2.0
	_tanah(rute, ujung)
	_pita(_tepi, lebar_trotoar, LANTAI, BAHAN_TROTOAR)
	_pita(_tengah, lebar_jalan, LANTAI - 0.03, BAHAN_JALAN)
	_garis_jalan()
	_gedung()
	_pohon_dan_lampu(rute)
	_tugu(rute)


func _tanah(rute: Rute, ujung: float) -> void:
	var kotak := Rect2(rute.pada(0.0), Vector2.ZERO)
	var di := 0.0
	while di <= ujung:
		kotak = kotak.expand(rute.pada(di))
		di += 10.0
	kotak = kotak.grow(160.0)
	var bidang := PlaneMesh.new()
	bidang.size = kotak.size
	var tengah := kotak.get_center()
	_tambah(bidang, BAHAN_JALAN, Transform3D(Basis(), Vector3(tengah.x, LANTAI - 0.12, -tengah.y)))


func _tambah(bentuk: Mesh, bahan: Material, tempat: Transform3D) -> void:
	var m := MeshInstance3D.new()
	m.mesh = bentuk
	m.material_override = bahan
	m.transform = tempat
	m.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(m)


func _banyak(bentuk: Mesh, bahan: Material, tempat: Array[Transform3D]) -> void:
	if tempat.is_empty():
		return
	var mm := MultiMesh.new()
	mm.transform_format = MultiMesh.TRANSFORM_3D
	mm.mesh = bentuk
	mm.instance_count = tempat.size()
	for i in tempat.size():
		mm.set_instance_transform(i, tempat[i])
	var m := MultiMeshInstance3D.new()
	m.multimesh = mm
	m.material_override = bahan
	m.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(m)


func _pita(garis: PackedVector2Array, lebar: float, tinggi: float, bahan: Material) -> void:
	var posisi := PackedVector3Array()
	var normal := PackedVector3Array()
	var uv := PackedVector2Array()
	var urutan := PackedInt32Array()
	var jauh := 0.0
	for i in garis.size():
		var d := (garis[mini(garis.size() - 1, i + 1)] - garis[maxi(0, i - 1)]).normalized()
		var kanan := Vector2(d.y, -d.x) * lebar / 2.0
		if i > 0:
			jauh += garis[i].distance_to(garis[i - 1])
		posisi.append(Rute.ke_dunia(garis[i] - kanan, tinggi))
		posisi.append(Rute.ke_dunia(garis[i] + kanan, tinggi))
		uv.append(Vector2(0.0, jauh))
		uv.append(Vector2(lebar, jauh))
		normal.append(Vector3.UP)
		normal.append(Vector3.UP)
		if i > 0:
			var a := (i - 1) * 2
			urutan.append_array([a, a + 2, a + 1, a + 1, a + 2, a + 3])
	var data := []
	data.resize(Mesh.ARRAY_MAX)
	data[Mesh.ARRAY_VERTEX] = posisi
	data[Mesh.ARRAY_NORMAL] = normal
	data[Mesh.ARRAY_TEX_UV] = uv
	data[Mesh.ARRAY_INDEX] = urutan
	var bentuk := ArrayMesh.new()
	bentuk.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, data)
	_tambah(bentuk, bahan, Transform3D())


func _garis_jalan() -> void:
	var garis: Array[Transform3D] = []
	for i in range(1, _tengah.size() - 1, 3):
		var d := _tengah[i + 1] - _tengah[i - 1]
		if d.length() > 1.0:
			garis.append(Transform3D(Basis(Vector3.UP, atan2(-d.x, d.y)), Rute.ke_dunia(_tengah[i], LANTAI - 0.02)))
	var bentuk := PlaneMesh.new()
	bentuk.size = Vector2(0.14, 2.6)
	_banyak(bentuk, BAHAN_GARIS, garis)


## True bila kotak gedung tidak menutupi trotoar atau jalan.
func _bebas(tempat: Vector2, arah: Vector2, ukuran: Vector2) -> bool:
	var kanan := Vector2(arah.y, -arah.x)
	for i in _tepi.size():
		var a := _tepi[i] - tempat
		var b := _tengah[i] - tempat
		if absf(a.dot(kanan)) < ukuran.x / 2.0 + 3.0 and absf(a.dot(arah)) < ukuran.y / 2.0 + 3.0:
			return false
		if absf(b.dot(kanan)) < ukuran.x / 2.0 + 5.0 and absf(b.dot(arah)) < ukuran.y / 2.0 + 5.0:
			return false
	return true


func _gedung() -> void:
	var gedung: Array[Transform3D] = []
	var neon: Array[Transform3D] = []
	for sisi: float in [1.0, -1.0]:
		for baris in 2:
			var i := 1
			while i < _tepi.size() - 1:
				var arah := (_tepi[i + 1] - _tepi[i - 1]).normalized()
				var kanan := Vector2(arah.y, -arah.x)
				var ukuran := Vector2(_rng.randf_range(9.0, 14.0), _rng.randf_range(9.0, 15.0))
				var tinggi := _rng.randf_range(9.0, 24.0) + 14.0 * baris
				var tepi_dalam := 5.4 if sisi > 0.0 else geser_jalan + lebar_jalan / 2.0 + 4.0
				var tempat := _tepi[i] + kanan * sisi * (tepi_dalam + ukuran.x / 2.0 + baris * 17.0)
				# Akhir rute dibiarkan terbuka untuk tugu.
				if tempat.distance_to(_tepi[-13]) > 26.0 and _bebas(tempat, arah, ukuran):
					var putar := Basis(Vector3.UP, atan2(-arah.x, arah.y))
					gedung.append(Transform3D(putar * Basis.from_scale(Vector3(ukuran.x, tinggi, ukuran.y)), Rute.ke_dunia(tempat, tinggi / 2.0 - 0.1)))
					if baris == 0 and _rng.randf() < 0.55:
						var muka := tempat - kanan * sisi * (ukuran.x / 2.0 + 0.12)
						neon.append(Transform3D(putar * Basis.from_scale(Vector3(0.12, _rng.randf_range(2.5, 6.0), 0.35)), Rute.ke_dunia(muka + arah * _rng.randf_range(-3.0, 3.0), _rng.randf_range(4.5, 6.5))))
				i += ceili((ukuran.y + _rng.randf_range(0.5, 3.0)) / 2.0)
	var kotak := BoxMesh.new()
	_banyak(kotak, BAHAN_GEDUNG, gedung)
	_banyak(kotak, BAHAN_NEON, neon)


func _pohon_dan_lampu(rute: Rute) -> void:
	var batang: Array[Transform3D] = []
	var daun: Array[Transform3D] = []
	var tiang: Array[Transform3D] = []
	var lampu: Array[Transform3D] = []
	for i in range(4, _tepi.size() - 4, 4):
		var arah := (_tepi[i + 1] - _tepi[i - 1]).normalized()
		var kanan := Vector2(arah.y, -arah.x)
		# Tanpa pohon menjelang tikungan, supaya lambang belok tidak tertutup.
		var dekat_belok := false
		for l in rute.langkah:
			var sisa: float = l["di"] - (i * 2.0 - 20.0)
			dekat_belok = dekat_belok or (l["di"] > 0.0 and sisa > -8.0 and sisa < 26.0)
		if i % 8 == 4 and dekat_belok:
			continue
		if i % 8 == 4:
			var p := _tepi[i] + kanan * (lebar_trotoar / 2.0 + 0.9)
			var tinggi := _rng.randf_range(3.0, 4.0)
			batang.append(Transform3D(Basis.from_scale(Vector3(1.0, tinggi, 1.0)), Rute.ke_dunia(p, tinggi / 2.0 - 0.1)))
			for k in 4:
				var geser := Vector3(_rng.randf_range(-0.9, 0.9), _rng.randf_range(-0.3, 1.1), _rng.randf_range(-0.9, 0.9))
				daun.append(Transform3D(Basis.from_scale(Vector3.ONE * _rng.randf_range(1.0, 1.6)), Rute.ke_dunia(p, tinggi + 0.6) + geser))
		else:
			var p := _tepi[i] - kanan * (lebar_trotoar / 2.0 + 0.15)
			tiang.append(Transform3D(Basis.from_scale(Vector3(0.4, 5.0, 0.4)), Rute.ke_dunia(p, 2.4)))
			lampu.append(Transform3D(Basis.from_scale(Vector3(0.22, 0.12, 0.22)), Rute.ke_dunia(p, 4.95)))
	var silinder := CylinderMesh.new()
	silinder.top_radius = 0.11
	silinder.bottom_radius = 0.16
	silinder.height = 1.0
	silinder.radial_segments = 10
	silinder.rings = 1
	var bola := SphereMesh.new()
	bola.radial_segments = 16
	bola.rings = 8
	bola.radius = 1.0
	bola.height = 2.0
	_banyak(silinder, BAHAN_BATANG, batang)
	_banyak(silinder, BAHAN_BATANG, tiang)
	_banyak(bola, BAHAN_DAUN, daun)
	_banyak(bola, BAHAN_LAMPU, lampu)


func _tugu(rute: Rute) -> void:
	var arah := rute.arah(rute.total())
	var tempat := Rute.ke_dunia(rute.tujuan + arah * 7.0)
	for lapis in [[0.0, 5.0, 4.4, 0.8], [0.8, 3.4, 3.0, 0.9], [1.7, 1.7, 0.8, 15.0], [16.7, 1.1, 0.05, 2.2]]:
		var s := CylinderMesh.new()
		s.bottom_radius = lapis[1]
		s.top_radius = lapis[2]
		s.height = lapis[3]
		s.radial_segments = 8
		_tambah(s, BAHAN_NEON if lapis[0] > 10.0 else BAHAN_TROTOAR, Transform3D(Basis(), tempat + Vector3.UP * (lapis[0] + lapis[3] / 2.0 - 0.1)))
	var cincin := TorusMesh.new()
	cincin.inner_radius = 3.1
	cincin.outer_radius = 3.25
	_tambah(cincin, BAHAN_NEON, Transform3D(Basis(), tempat + Vector3.UP * 1.65))
