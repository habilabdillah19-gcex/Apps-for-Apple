class_name PetaRute
extends Control
## Gambar seluruh rute, utara di atas. Ini bukan peta jalan; Map.AR Android memakai MapLibre untuk itu.

const HURUF := preload("res://font/Inter-Bold.ttf")

var rute: Rute
var progres := 0.0
var arah := 0.0


func atur(rute_baru: Rute, progres_baru: float, arah_baru: float) -> void:
	rute = rute_baru
	progres = progres_baru
	arah = arah_baru
	queue_redraw()


func _draw() -> void:
	draw_rect(Rect2(Vector2.ZERO, size), Warna.NAVY)
	if rute == null:
		return
	var kotak := Rect2(rute.titik[0], Vector2.ZERO).expand(rute.tujuan)
	for p in rute.titik:
		kotak = kotak.expand(p)
	var ruang := Rect2(56, 96, maxf(size.x - 112.0, 40.0), maxf(size.y - 260.0 - Iklan.ruang_bawah, 40.0))
	var skala := minf(ruang.size.x / maxf(kotak.size.x, 1.0), ruang.size.y / maxf(kotak.size.y, 1.0))
	var tengah := kotak.get_center()
	var ke_layar := func(p: Vector2) -> Vector2:
		return ruang.get_center() + Vector2(p.x - tengah.x, tengah.y - p.y) * skala
	var petak := 20.0
	while petak * skala < 28.0:
		petak *= 2.0
	var x := floorf((tengah.x - size.x / 2.0 / skala) / petak) * petak
	while (x - tengah.x) * skala < size.x / 2.0:
		var a: Vector2 = ke_layar.call(Vector2(x, 0))
		draw_line(Vector2(a.x, 0), Vector2(a.x, size.y), Color("eaf4f2", 0.06), 1.0)
		x += petak
	var y := floorf((tengah.y - size.y / 2.0 / skala - ruang.size.y / skala) / petak) * petak
	while (y - tengah.y) * skala < size.y:
		var b: Vector2 = ke_layar.call(Vector2(0, y))
		draw_line(Vector2(0, b.y), Vector2(size.x, b.y), Color("eaf4f2", 0.06), 1.0)
		y += petak
	var garis := PackedVector2Array()
	for p in rute.titik:
		garis.append(ke_layar.call(p))
	draw_polyline(garis, Color("52ffc0", 0.35), 9.0, true)
	var sisa := PackedVector2Array([ke_layar.call(rute.pada(progres))])
	for i in rute.titik.size():
		if rute.panjang[i] > progres:
			sisa.append(garis[i])
	if sisa.size() > 1:
		draw_polyline(sisa, Warna.MINT, 6.0, true)
	var t: Vector2 = ke_layar.call(rute.tujuan)
	draw_circle(t, 11.0, Warna.PUTIH, true, -1.0, true)
	draw_circle(t, 8.0, Warna.TUJUAN, true, -1.0, true)
	var lebar := HURUF.get_string_size(rute.nama_tujuan, HORIZONTAL_ALIGNMENT_LEFT, -1, 16).x
	draw_string(HURUF, Vector2(clampf(t.x - lebar / 2.0, 16.0, maxf(16.0, size.x - lebar - 16.0)), t.y - 20.0), rute.nama_tujuan, HORIZONTAL_ALIGNMENT_LEFT, -1, 16, Warna.TUJUAN_TERANG)
	var saya: Vector2 = ke_layar.call(rute.pada(progres))
	draw_circle(saya, 22.0, Color("52ffc0", 0.22), true, -1.0, true)
	draw_set_transform(saya, deg_to_rad(arah))
	draw_colored_polygon(PackedVector2Array([Vector2(0, -13), Vector2(10, 10), Vector2(0, 5.5), Vector2(-10, 10)]), Warna.PUTIH)
	draw_set_transform(Vector2.ZERO)
	# Skala jarak.
	draw_line(Vector2(20, size.y - 24 - Iklan.ruang_bawah), Vector2(20 + petak * skala, size.y - 24 - Iklan.ruang_bawah), Warna.PUTIH, 3.0, true)
	draw_string(HURUF, Vector2(20, size.y - 32 - Iklan.ruang_bawah), "%d m" % petak, HORIZONTAL_ALIGNMENT_LEFT, -1, 13, Warna.PUTIH)
