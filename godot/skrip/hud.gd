class_name Hud
extends Control
## Tulisan dan tombol di atas gambar. Tanpa kartu dan tanpa border hitam; tengah layar milik jalan.

signal lanjut_ditekan
signal jeda_ditekan
signal akhiri_ditekan
signal latar_ditekan
signal radar_ditekan

@onready var pita: PitaKompas = %PitaKompas
@onready var radar: Radar = %Radar
@onready var peta: PetaRute = %PetaRute
@onready var tombol_latar: TombolBundar = %Latar

var _tiba := false


func _ready() -> void:
	%Lanjut.pressed.connect(lanjut_ditekan.emit)
	%Jeda.pressed.connect(jeda_ditekan.emit)
	%Akhiri.pressed.connect(akhiri_ditekan.emit)
	%Selesai.pressed.connect(akhiri_ditekan.emit)
	%Latar.pressed.connect(latar_ditekan.emit)
	%Peta.pressed.connect(_buka_peta.bind(true))
	%PetaTiba.pressed.connect(_buka_peta.bind(true))
	%Kembali.pressed.connect(_buka_peta.bind(false))
	radar.ditekan.connect(radar_ditekan.emit)
	resized.connect(_susun)
	Iklan.ruang_berubah.connect(_susun)
	_susun()


func _buka_peta(buka: bool) -> void:
	%Peta_.visible = buka
	(%Kembali if buka else (%PetaTiba if _tiba else %Peta)).grab_focus(true)


func peta_terbuka() -> bool:
	return %Peta_.visible


func tutup_peta() -> void:
	_buka_peta(false)


## Menyesuaikan HP, tablet, dan layar mendatar, serta menjauh dari poni kamera dan bilah sistem.
func _susun() -> void:
	var samping := size.x > size.y and size.y < 600.0
	var luas := minf(size.x, size.y) >= 600.0
	var jarak := 24.0 if luas else 16.0
	var sempit := size.x < 390.0
	var cincin := 140.0 if luas else (96.0 if samping or sempit else 112.0)
	(%Sisa as Label).add_theme_font_size_override("font_size", 21 if sempit else 25)
	radar.custom_minimum_size = Vector2(cincin, cincin)
	(%Aksi as BoxContainer).vertical = not samping
	(%Instruksi as Label).add_theme_font_size_override("font_size", 26 if luas else (19 if samping else 22))
	(%SudahSampai as Label).add_theme_font_size_override("font_size", 28 if samping else 42)
	var sisip := _sisi_aman()
	for wadah: MarginContainer in [%Aman, %AmanPeta]:
		wadah.add_theme_constant_override("margin_left", roundi(jarak + sisip.x))
		wadah.add_theme_constant_override("margin_top", roundi(jarak / 2.0 + sisip.y))
		wadah.add_theme_constant_override("margin_right", roundi(jarak + sisip.z))
		wadah.add_theme_constant_override("margin_bottom", roundi(jarak / 2.0 + sisip.w + Iklan.ruang_bawah))


func _sisi_aman() -> Vector4:
	if not OS.has_feature("mobile"):
		return Vector4.ZERO
	var layar := Vector2(DisplayServer.window_get_size())
	var aman := DisplayServer.get_display_safe_area()
	if aman.size.x <= 0 or aman.size.y <= 0 or layar.x <= 0:
		return Vector4.ZERO
	var k := size.x / layar.x
	return Vector4(maxf(0.0, aman.position.x), maxf(0.0, aman.position.y), maxf(0.0, layar.x - aman.end.x), maxf(0.0, layar.y - aman.end.y)) * k


## data: berjalan, tiba, lemah, instruksi, status, sisa, detail, tujuan, judul, peringatan, jarak_tempuh, waktu_tempuh
func atur(data: Dictionary) -> void:
	_tiba = data["tiba"]
	var berjalan: bool = data["berjalan"]
	var lemah: bool = data["lemah"]
	%Atas.visible = not _tiba
	%Bawah.visible = not _tiba
	%TibaAtas.visible = _tiba
	%TibaBawah.visible = _tiba
	%Judul.text = data["judul"]
	%Instruksi.text = data["instruksi"]
	%Status.text = data["status"]
	%Status.visible = not str(data["status"]).is_empty()
	%Status.add_theme_color_override("font_color", Warna.AMBER_TEKS if lemah else Warna.MINT)
	%Sisa.text = data["sisa"]
	%Detail.text = data["detail"]
	%Tujuan.text = data["tujuan"]
	%Peringatan.text = data["peringatan"]
	%NamaTiba.text = data["tujuan"]
	%JarakTempuh.text = data["jarak_tempuh"]
	%WaktuTempuh.text = data["waktu_tempuh"]
	%Akhiri.visible = not berjalan
	%Lanjut.visible = not berjalan
	%Jeda.visible = berjalan
	%Latar.visible = not berjalan and data["latar_tersedia"]


## Nama tujuan di atas pin. titik = null bila pin tidak terlihat.
func tandai_tujuan(titik: Variant, nama: String, jarak: String) -> void:
	var penanda: Control = %Penanda
	penanda.visible = titik != null
	if titik == null:
		return
	%PenandaNama.text = nama
	%PenandaJarak.text = jarak
	penanda.reset_size()
	var p: Vector2 = titik - Vector2(penanda.size.x / 2.0, penanda.size.y + 8.0)
	penanda.position = Vector2(clampf(p.x, 12.0, maxf(12.0, size.x - penanda.size.x - 12.0)), p.y)
	# Tulisan tidak boleh menimpa instruksi di atas.
	penanda.visible = p.y > (%Atas as Control).get_global_rect().end.y - global_position.y
