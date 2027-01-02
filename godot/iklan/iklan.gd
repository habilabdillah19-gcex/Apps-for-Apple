extends Node
## Titik sambung iklan (autoload "Iklan") untuk seluruh aplikasi Map.AR. File ini tidak menampilkan iklan dan tidak memakai internet.
##
## Tulis kode iklan di res://iklan/penyedia.gd (extends Node). Bila file itu ada, isinya dijalankan
## otomatis sebagai anak dari node ini. Tanpa file itu, aplikasi berjalan seperti biasa.

const PENYEDIA := "res://iklan/penyedia.gd"

## Navigasi dimulai atau berakhir. Sembunyikan iklan selama navigasi supaya jalan tetap terlihat.
signal jalan_berubah(berjalan: bool)
## Pemakai sudah sampai dan ringkasan perjalanan muncul.
signal sudah_tiba
## Pemakai menekan Selesai di ringkasan perjalanan. Ini jeda yang wajar untuk iklan layar penuh.
signal perjalanan_ditutup
signal ruang_berubah

var _aplikasi: Object

var berjalan := false:
	set(nilai):
		if berjalan != nilai:
			berjalan = nilai
			jalan_berubah.emit(nilai)

## Tinggi tempat kosong di bawah layar untuk banner, dalam dp. Peta, panel, dan layar AR naik setinggi ini.
var ruang_bawah := 0.0:
	set(nilai):
		nilai = maxf(0.0, nilai)
		if ruang_bawah != nilai:
			ruang_bawah = nilai
			ruang_berubah.emit()
			if _aplikasi:
				_aplikasi.ruang_bawah(nilai)


func _ready() -> void:
	if Engine.has_singleton("MapAR"):
		_aplikasi = Engine.get_singleton("MapAR")
		_aplikasi.connect("jalan_berubah", func(nilai: bool) -> void: berjalan = nilai)
		_aplikasi.connect("sudah_tiba", sudah_tiba.emit)
		_aplikasi.connect("perjalanan_ditutup", perjalanan_ditutup.emit)
		berjalan = _aplikasi.sedang_navigasi()
	if not ResourceLoader.exists(PENYEDIA):
		return
	var skrip := load(PENYEDIA) as GDScript
	if skrip == null or not skrip.can_instantiate():
		push_error("Iklan: penyedia.gd tidak dapat dijalankan. Periksa galat skrip dan plugin iklannya.")
		return
	var penyedia: Variant = skrip.new()
	if penyedia is Node:
		add_child(penyedia)
	else:
		push_error("Iklan: penyedia.gd harus extends Node")
