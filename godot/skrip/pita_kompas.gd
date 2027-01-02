@tool
class_name PitaKompas
extends Control
## Pita arah di atas layar. Angka di tengah adalah arah pandang; titik merah muda adalah arah tujuan.

const HURUF := preload("res://font/Quicksand-Bold.ttf")
const ARAH := ["U", "TL", "T", "TG", "S", "BD", "B", "BL"]

@export var arah := 0.0
## NAN bila arah tujuan tidak ditampilkan.
var arah_tujuan := NAN
var lemah := false


func atur(arah_baru: float, tujuan: float, posisi_lemah: bool) -> void:
	arah = arah_baru
	arah_tujuan = tujuan
	lemah = posisi_lemah
	queue_redraw()


static func selisih(a: float, b: float) -> float:
	return fposmod(a - b + 180.0, 360.0) - 180.0


func _draw() -> void:
	var tengah := size.x / 2.0
	var satuan := minf(tengah, 330.0) / 54.0
	for sudut in range(0, 360, 5):
		var d := selisih(sudut, arah)
		if absf(d) > 52.0 or absf(d) < 8.0:
			continue
		var x := tengah + d * satuan
		var c := Warna.PUTIH
		c.a = maxf(0.25, 1.0 - pow(absf(d) / 52.0, 2.0) * 0.75)
		if sudut % 45 == 0:
			_teks(ARAH[sudut / 45], x, 19.0, 17, c)
			continue
		var kuat := sudut % 15 == 0
		if not kuat:
			c.a *= 0.7
		draw_line(Vector2(x, 8 if kuat else 11), Vector2(x, 18 if kuat else 15), c, 3.0 if kuat else 2.5, true)
	var tinta := Warna.AMBER if lemah else Warna.MINT
	_teks("%d°" % posmod(roundi(arah), 360), tengah, 20.0, 21, tinta)
	draw_polyline(PackedVector2Array([Vector2(tengah - 8, 32), Vector2(tengah, 27), Vector2(tengah + 8, 32)]), tinta, 3.5, true)
	if not is_nan(arah_tujuan):
		var d := selisih(arah_tujuan, arah)
		if absf(d) <= 52.0:
			var p := Vector2(tengah + d * satuan, 30)
			draw_circle(p, 6.5, Warna.PUTIH, true, -1.0, true)
			draw_circle(p, 4.5, Warna.TUJUAN, true, -1.0, true)


func _teks(teks: String, x: float, dasar: float, ukuran: int, c: Color) -> void:
	var lebar := HURUF.get_string_size(teks, HORIZONTAL_ALIGNMENT_LEFT, -1, ukuran).x
	draw_string(HURUF, Vector2(x - lebar / 2.0, dasar), teks, HORIZONTAL_ALIGNMENT_LEFT, -1, ukuran, c)
