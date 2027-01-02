extends Node3D
## Pratinjau AR di komputer: rute contoh, jalan simulasi, benda AR, dan HUD.
## Aplikasi di HP memakai peta, GPS, kamera, dan HUD dari android-mapar/, lalu lapisan_ar.gd untuk benda AR-nya.
##
## Komputer: seret tetikus = melihat sekitar, Spasi = jalan/berhenti, panah atas = jalan cepat,
## G = coba posisi lemah, M = peta, R = ulang.

@export_file("*.geojson", "*.json") var file_rute := "res://data/rute_contoh.geojson"
@export var laju_jalan := 1.35
@export var galat_baik := 6.0
@export var galat_lemah := 24.0
var rute: Rute
var progres := 0.0
var berjalan := false
var tiba := false
var lemah := false

var _detik := 0.0
var _waktu_tempuh := 0.0
var _lihat := Vector2.ZERO
var _langkah_terakhir := -1.0

@onready var kamera: Camera3D = $Kamera
@onready var dunia: DuniaAR = $DuniaAR
@onready var kota: JalanSimulasi = $JalanSimulasi
@onready var hud: Hud = $LapisanHud/Hud
@onready var _panah_mulai := dunia.panah_mulai


func _ready() -> void:
	_sesuaikan_layar()
	if OS.has_feature("mobile"):
		get_window().size_changed.connect(_sesuaikan_layar)
		DisplayServer.screen_set_keep_on(true)
	get_tree().quit_on_go_back = false
	hud.lanjut_ditekan.connect(_jalan.bind(true))
	hud.jeda_ditekan.connect(_jalan.bind(false))
	hud.akhiri_ditekan.connect(_akhiri)
	hud.radar_ditekan.connect(_ganti_lemah)
	if not muat_rute(file_rute):
		push_error("Rute tidak dapat dibaca: " + file_rute)
		return
	kota.bangun(rute)


## Ukuran tulisan dan tombol mengikuti kerapatan layar (dp), seperti di Android biasa.
func _sesuaikan_layar() -> void:
	if OS.has_feature("mobile"):
		get_window().content_scale_factor = maxf(1.0, DisplayServer.screen_get_dpi() / 160.0)


func muat_rute(jalur: String) -> bool:
	var baru := Rute.dari_file(jalur)
	if baru == null:
		return false
	rute = baru
	ulang()
	return true


func ulang() -> void:
	progres = 0.0
	_waktu_tempuh = 0.0
	tiba = false
	berjalan = false
	lemah = false
	_lihat = Vector2.ZERO
	_langkah_terakhir = -1.0
	if hud.peta_terbuka():
		hud.tutup_peta()
	dunia.rute_berubah()


func _akhiri() -> void:
	var selesai := tiba
	ulang()
	if selesai:
		Iklan.perjalanan_ditutup.emit()


func _jalan(nilai: bool) -> void:
	berjalan = nilai and not tiba and rute != null


func _ganti_lemah() -> void:
	lemah = not lemah


# ---- Tiap bingkai ----

func _process(delta: float) -> void:
	if rute == null:
		_perbarui_hud(0.0)
		return
	_detik += delta
	var laju := laju_jalan * (4.0 if Input.is_key_pressed(KEY_UP) else 1.0)
	if berjalan and not hud.peta_terbuka():
		progres = minf(progres + laju * delta, rute.total())
		_waktu_tempuh += delta * laju / laju_jalan
	if not tiba and progres >= rute.total() - 0.3:
		tiba = true
		berjalan = false
		Input.vibrate_handheld(120)
		Iklan.sudah_tiba.emit()
	Iklan.berjalan = berjalan
	_atur_kamera(delta)
	var arah := _arah_pandang()
	dunia.skala_lambang = 0.6 if hud.size.y < 480.0 else 1.0
	dunia.panah_mulai = _awal_panah()
	dunia.perbarui(rute, progres, kamera.global_position, arah, _detik, berjalan, tiba, galat_lemah if lemah else galat_baik)
	_getar_di_tikungan()
	_perbarui_hud(arah)


func _atur_kamera(delta: float) -> void:
	var layar := get_viewport().get_visible_rect().size
	kamera.fov = 63.0 if layar.y >= layar.x else 43.0
	kamera.position = Rute.ke_dunia(rute.pada(progres), DuniaAR.TINGGI_MATA)
	# Kepala menoleh lebih dulu ke arah jalan di depan, lalu ditambah seretan jari.
	if berjalan:
		_lihat = _lihat.lerp(Vector2.ZERO, 1.0 - exp(-delta * 0.6))
	var depan := rute.halus(progres + 5.0) - rute.pada(progres - 0.5)
	if depan.length() < 1.0:
		depan = rute.arah(rute.total())
	kamera.basis = Basis(Vector3.UP, atan2(-depan.x, depan.y) + _lihat.x) * Basis(Vector3.RIGHT, _lihat.y - 0.04)


## Bila HUD naik karena ada banner, panah terdekat ikut menjauh supaya tidak menimpa tulisan.
func _awal_panah() -> float:
	var skala := DuniaAR.TINGGI_MATA * hud.size.y / 2.0 / tan(deg_to_rad(kamera.fov) / 2.0)
	return minf(8.0, 1.0 / maxf(0.01, 1.0 / _panah_mulai - Iklan.ruang_bawah / skala))


func _arah_pandang() -> float:
	var d := -kamera.global_basis.z
	return Rute.arah_kompas(Vector2(d.x, -d.z))


func _getar_di_tikungan() -> void:
	var berikut := rute.langkah_berikut(progres)
	if berjalan and _langkah_terakhir >= 0.0 and berikut["di"] != _langkah_terakhir:
		Input.vibrate_handheld(40)
	_langkah_terakhir = berikut["di"]


func _perbarui_hud(arah: float) -> void:
	var data := {
		"berjalan": berjalan, "tiba": tiba, "lemah": lemah, "instruksi": "", "status": "Posisi belum stabil · lihat peta" if lemah else "", "sisa": "—", "detail": "",
		"tujuan": "", "judul": "SIMULASI · BUKAN NAVIGASI", "jarak_tempuh": "", "waktu_tempuh": "",
		"latar_tersedia": false,
		"peringatan": "Posisi disimulasikan. Perhatikan jalan dan sekitar.",
	}
	if rute != null:
		var sisa := rute.total() - progres
		data["instruksi"] = rute.langkah_berikut(progres)["teks"]
		data["sisa"] = Rute.teks_jarak(sisa) + " lagi"
		data["detail"] = "%s · ±%d m" % [Rute.teks_waktu(sisa / laju_jalan), galat_lemah if lemah else galat_baik]
		data["tujuan"] = rute.nama_tujuan
		data["jarak_tempuh"] = Rute.teks_jarak(rute.total())
		data["waktu_tempuh"] = Rute.teks_waktu(_waktu_tempuh)
		hud.pita.atur(arah, Rute.arah_kompas(rute.tujuan - rute.pada(progres)), lemah)
		hud.radar.atur(rute, progres, arah, galat_baik, lemah)
		if hud.peta_terbuka():
			hud.peta.atur(rute, progres, arah)
		_tandai_pin()
	hud.atur(data)


func _tandai_pin() -> void:
	var titik: Variant = null
	if dunia.pin.visible and not tiba:
		var puncak: Vector3 = dunia.pin.puncak()
		if not kamera.is_position_behind(puncak):
			var p := kamera.unproject_position(puncak)
			if Rect2(Vector2.ZERO, hud.size).has_point(p):
				titik = p
	hud.tandai_tujuan(titik, rute.nama_tujuan, Rute.teks_jarak(rute.pada(progres).distance_to(rute.tujuan)))


# ---- Masukan ----

func _unhandled_input(kejadian: InputEvent) -> void:
	# Sentuhan sudah diteruskan sebagai tetikus oleh Godot.
	if kejadian is InputEventMouseMotion and kejadian.button_mask & MOUSE_BUTTON_MASK_LEFT:
		var kepekaan := deg_to_rad(kamera.fov) / hud.size.y
		_lihat.x = wrapf(_lihat.x + kejadian.relative.x * kepekaan, -PI, PI)
		_lihat.y = clampf(_lihat.y + kejadian.relative.y * kepekaan, -1.2, 1.2)
	elif kejadian is InputEventKey and kejadian.pressed and not kejadian.echo:
		match kejadian.keycode:
			KEY_SPACE: _jalan(not berjalan)
			KEY_G: _ganti_lemah()
			KEY_R: ulang()
			KEY_M: hud._buka_peta(not hud.peta_terbuka())


func _notification(apa: int) -> void:
	match apa:
		NOTIFICATION_WM_GO_BACK_REQUEST:
			if hud.peta_terbuka():
				hud.tutup_peta()
			else:
				get_tree().quit()
