@tool
class_name Radar
extends Control
## Peta bundar di sekitar pemakai, arah pandang selalu ke atas. Cincin luar = kemajuan rute.

signal ditekan

const HURUF := preload("res://font/Quicksand-Bold.ttf")
const JANGKAUAN := 60.0

var rute: Rute
var progres := 0.0
var arah := 0.0
var galat := 6.0
var lemah := false


func atur(rute_baru: Rute, progres_baru: float, arah_baru: float, galat_baru: float, posisi_lemah: bool) -> void:
	rute = rute_baru
	progres = progres_baru
	arah = arah_baru
	galat = galat_baru
	lemah = posisi_lemah
	queue_redraw()


func _gui_input(kejadian: InputEvent) -> void:
	if kejadian is InputEventMouseButton and kejadian.pressed and kejadian.button_index == MOUSE_BUTTON_LEFT:
		ditekan.emit()
		accept_event()


func _draw() -> void:
	var x := minf(size.x, size.y) / 2.0
	var pusat := Vector2(x, x)
	var cincin := x - 5.0
	var r := cincin - 6.0
	var tinta := Warna.AMBER_TEKS if lemah else Warna.MINT
	draw_circle(pusat, r, Color("0c121a", 0.55), true, -1.0, true)
	var bagian := 0.0
	if rute != null:
		bagian = clampf(progres / rute.total(), 0.0, 1.0)
		if lemah:
			var teks := "%d%%" % roundi(bagian * 100.0)
			var lebar := HURUF.get_string_size(teks, HORIZONTAL_ALIGNMENT_LEFT, -1, 24).x
			draw_string(HURUF, pusat + Vector2(-lebar / 2.0, 9), teks, HORIZONTAL_ALIGNMENT_LEFT, -1, 24, tinta)
		else:
			_gambar_rute(pusat, r)
	draw_circle(pusat, cincin, Warna.CINCIN_REDUP, false, 5.0, true)
	if bagian > 0.0:
		draw_arc(pusat, cincin, -PI / 2.0, -PI / 2.0 + TAU * bagian, 64, tinta, 5.0, true)


func _gambar_rute(pusat: Vector2, r: float) -> void:
	var skala := r / JANGKAUAN
	var dari := rute.pada(progres)
	var putar := Transform2D(-deg_to_rad(arah), pusat)
	var ke_layar := func(p: Vector2) -> Vector2:
		return putar * (Vector2(p.x - dari.x, dari.y - p.y) * skala)
	# Bagian yang sudah dilalui redup, sisanya terang.
	for bagian in [[maxf(0.0, progres - 58.0), progres, Color("eaf4f2", 0.5), 2.6], [progres, minf(rute.total(), progres + 75.0), Warna.MINT, 5.0]]:
		var garis := PackedVector2Array()
		var di: float = bagian[0]
		while di <= bagian[1]:
			var p: Vector2 = ke_layar.call(rute.pada(di))
			if p.distance_to(pusat) > r - 2.0:
				if garis.size() > 1:
					draw_polyline(garis, bagian[2], bagian[3], true)
				garis.clear()
			else:
				garis.append(p)
			di += 2.0
		if garis.size() > 1:
			draw_polyline(garis, bagian[2], bagian[3], true)
	draw_circle(pusat, clampf(galat * skala, 10.0, r), Color("52ffc0", 0.22), true, -1.0, true)
	var t: Vector2 = ke_layar.call(rute.tujuan)
	if t.distance_to(pusat) > r - 7.0:
		t = pusat + (t - pusat).normalized() * (r - 7.0)
	draw_circle(t, 6.5, Warna.PUTIH, true, -1.0, true)
	draw_circle(t, 4.8, Warna.TUJUAN, true, -1.0, true)
	draw_colored_polygon(PackedVector2Array([pusat + Vector2(0, -10), pusat + Vector2(8, 8), pusat + Vector2(0, 4.5), pusat + Vector2(-8, 8)]), Warna.PUTIH)
