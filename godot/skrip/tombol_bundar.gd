@tool
class_name TombolBundar
extends BaseButton
## Tombol bundar dengan nama di bawahnya. Seluruh kolom bisa disentuh.

enum Ikon { PETA, TUTUP, LANJUT, SELESAI, JEDA, KAMERA, KOTA, KEMBALI }

@export var ikon := Ikon.PETA:
	set(nilai):
		ikon = nilai
		queue_redraw()
@export var nama := "Peta":
	set(nilai):
		nama = nilai
		tooltip_text = ""
		queue_redraw()
## Tombol utama lebih besar dan berisi mint penuh.
@export var utama := false:
	set(nilai):
		utama = nilai
		update_minimum_size()
		queue_redraw()

const HURUF := preload("res://font/Inter-Bold.ttf")


func _get_minimum_size() -> Vector2:
	var d := 74.0 if utama else 60.0
	return Vector2(maxf(d, 64.0), d + 22.0)


func _init() -> void:
	focus_mode = Control.FOCUS_ALL
	button_down.connect(queue_redraw)
	button_up.connect(queue_redraw)
	focus_entered.connect(queue_redraw)
	focus_exited.connect(queue_redraw)


func _draw() -> void:
	var d := 74.0 if utama else 60.0
	var pusat := Vector2(size.x / 2.0, d / 2.0)
	var r := d / 2.0 - 3.0
	draw_circle(pusat, r, Warna.MINT if utama else Warna.ISI_TOMBOL, true, -1.0, true)
	if not utama:
		draw_circle(pusat, r - 1.3, Warna.TEPI_TOMBOL, false, 2.4, true)
	if button_pressed or get_draw_mode() == DRAW_PRESSED:
		draw_circle(pusat, r, Color(1, 1, 1, 0.25), true, -1.0, true)
	if has_focus(true):
		draw_circle(pusat, r + 2.0, Warna.PUTIH, false, 2.0, true)
	var s := d * 0.44 / 24.0
	var warna := Warna.DI_ATAS_MINT if utama else Warna.PUTIH
	for garis in _garis():
		var titik := PackedVector2Array()
		for p: Vector2 in garis:
			titik.append(pusat + (p - Vector2(12, 12)) * s)
		draw_polyline(titik, warna, 2.4 * s, true)
		for p in titik:
			draw_circle(p, 1.08 * s, warna, true, -1.0, true)
	if ikon == Ikon.KAMERA:
		draw_circle(pusat + Vector2(0, 1) * s, 3.4 * s, warna, false, 2.2 * s, true)
	var lebar := HURUF.get_string_size(nama, HORIZONTAL_ALIGNMENT_LEFT, -1, 13).x
	draw_string(HURUF, Vector2((size.x - lebar) / 2.0, d + 15.0), nama, HORIZONTAL_ALIGNMENT_LEFT, -1, 13, Warna.PUTIH)


func _garis() -> Array:
	match ikon:
		Ikon.PETA:
			return [[Vector2(4, 6.5), Vector2(9, 4.5), Vector2(15, 6.5), Vector2(20, 4.5), Vector2(20, 17.5), Vector2(15, 19.5), Vector2(9, 17.5), Vector2(4, 19.5), Vector2(4, 6.5)],
				[Vector2(9, 4.5), Vector2(9, 17.5)], [Vector2(15, 6.5), Vector2(15, 19.5)]]
		Ikon.TUTUP:
			return [[Vector2(7, 7), Vector2(17, 17)], [Vector2(17, 7), Vector2(7, 17)]]
		Ikon.LANJUT:
			return [[Vector2(7, 12), Vector2(12, 7), Vector2(17, 12)], [Vector2(7, 17), Vector2(12, 12), Vector2(17, 17)]]
		Ikon.SELESAI:
			return [[Vector2(5.5, 12.5), Vector2(10, 17), Vector2(18.5, 7.5)]]
		Ikon.JEDA:
			return [[Vector2(9, 7), Vector2(9, 17)], [Vector2(15, 7), Vector2(15, 17)]]
		Ikon.KAMERA:
			return [[Vector2(3.5, 8), Vector2(8, 8), Vector2(9.5, 5.5), Vector2(14.5, 5.5), Vector2(16, 8), Vector2(20.5, 8), Vector2(20.5, 18.5), Vector2(3.5, 18.5), Vector2(3.5, 8)]]
		Ikon.KOTA:
			return [[Vector2(4, 19), Vector2(4, 10), Vector2(10, 10), Vector2(10, 19)], [Vector2(10, 12), Vector2(10, 5), Vector2(16, 5), Vector2(16, 19)], [Vector2(16, 12), Vector2(20, 12), Vector2(20, 19), Vector2(4, 19)]]
		_:
			return [[Vector2(19, 12), Vector2(5, 12)], [Vector2(11, 6), Vector2(5, 12), Vector2(11, 18)]]
