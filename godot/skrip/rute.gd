class_name Rute
extends RefCounted
## Rute jalan kaki dari GeoJSON (LineString WGS84), format yang sama dengan ekspor Map.AR.
## Titik disimpan dalam meter terhadap titik awal: x = timur, y = utara.

const METER_PER_DERAJAT := 111195.0
## Langkah dianggap selesai sejauh ini sebelum tikungannya.
const LANGKAH_SELESAI := 3.0

var titik := PackedVector2Array()
var panjang := PackedFloat64Array()
## Tiap langkah: {di: float, teks: String, sudut: float}. Sudut 90 = kanan, -90 = kiri, 0 = lurus.
var langkah: Array[Dictionary] = []
var tujuan := Vector2.ZERO
var nama_tujuan := ""


static func dari_file(jalur: String) -> Rute:
	var isi := FileAccess.get_file_as_string(jalur)
	if isi.is_empty():
		push_error("Rute tidak terbaca: " + jalur)
		return null
	return dari_json(isi)


static func dari_json(isi: String) -> Rute:
	var pembaca := JSON.new()
	if pembaca.parse(isi) != OK or not pembaca.data is Dictionary:
		push_error("GeoJSON tidak sah: " + pembaca.get_error_message())
		return null
	var fitur: Dictionary = pembaca.data
	if fitur.get("type") == "FeatureCollection":
		var semua: Array = fitur.get("features", [])
		if semua.size() != 1:
			push_error("GeoJSON harus berisi satu LineString")
			return null
		fitur = semua[0]
	var bentuk: Variant = fitur.get("geometry", fitur)
	if not bentuk is Dictionary or bentuk.get("type") != "LineString":
		push_error("GeoJSON harus berisi satu LineString")
		return null
	var koordinat: Array = bentuk.get("coordinates", [])
	if koordinat.size() < 2:
		push_error("Rute terlalu pendek")
		return null

	var rute := Rute.new()
	var bujur0: float = koordinat[0][0]
	var lintang0: float = koordinat[0][1]
	var skala_x := METER_PER_DERAJAT * cos(deg_to_rad(lintang0))
	var ke_meter := func(bujur: float, lintang: float) -> Vector2:
		return Vector2((bujur - bujur0) * skala_x, (lintang - lintang0) * METER_PER_DERAJAT)
	# Titik kembar dibuang, tetapi nomor asalnya diingat karena langkah menunjuk ke nomor itu.
	var nomor := PackedInt32Array()
	for k in koordinat:
		var p: Vector2 = ke_meter.call(k[0], k[1])
		if rute.titik.is_empty() or rute.titik[-1].distance_to(p) > 0.05:
			rute.titik.append(p)
		nomor.append(rute.titik.size() - 1)
	if rute.titik.size() < 2:
		push_error("Rute terlalu pendek")
		return null
	rute._hitung_panjang()

	var sifat: Dictionary = {}
	if fitur.get("properties") is Dictionary:
		sifat = fitur["properties"]
	rute.nama_tujuan = str(sifat.get("name", "Tujuan"))
	rute.tujuan = rute.titik[-1]
	if sifat.get("destination") is Dictionary:
		var t: Dictionary = sifat["destination"]
		rute.nama_tujuan = str(t.get("name", rute.nama_tujuan))
		rute.tujuan = ke_meter.call(t.get("lon", bujur0), t.get("lat", lintang0))
	rute.nama_tujuan = rute.nama_tujuan.split(",")[0].strip_edges()
	if sifat.get("steps") is Array:
		for s: Dictionary in sifat["steps"]:
			var i := clampi(int(s.get("index", 0)), 0, nomor.size() - 1)
			var teks := str(s.get("instruction", ""))
			rute.langkah.append({"di": rute.panjang[nomor[i]], "teks": teks, "sudut": sudut_belok(teks)})
	if rute.langkah.size() < 2:
		rute._cari_belokan()
	return rute


func _hitung_panjang() -> void:
	panjang.resize(titik.size())
	panjang[0] = 0.0
	for i in range(1, titik.size()):
		panjang[i] = panjang[i - 1] + titik[i - 1].distance_to(titik[i])


## Untuk GeoJSON tanpa langkah: belokan dicari dari bentuk garis.
func _cari_belokan() -> void:
	langkah.clear()
	langkah.append({"di": 0.0, "teks": "Ikuti jalur", "sudut": NAN})
	var di := 8.0
	while di < total() - 8.0:
		var belok := _belok_di(di)
		if absf(belok) >= 48.0:
			# Puncak belokan: titik dengan perubahan arah terbesar di sekitarnya.
			var puncak := di
			var cari := di
			while cari < minf(di + 12.0, total() - 8.0):
				if absf(_belok_di(cari)) > absf(_belok_di(puncak)) + 0.5:
					puncak = cari
				cari += 1.0
			belok = _belok_di(puncak)
			langkah.append({"di": puncak, "teks": "Belok kanan" if belok > 0.0 else "Belok kiri", "sudut": 90.0 if belok > 0.0 else -90.0})
			di = puncak + 14.0
		else:
			di += 1.0
	langkah.append({"di": total(), "teks": "Menuju " + nama_tujuan, "sudut": NAN})


func _belok_di(di: float) -> float:
	var a := pada(di) - pada(di - 8.0)
	var b := pada(di + 8.0) - pada(di)
	return rad_to_deg(b.angle_to(a))


static func sudut_belok(teks: String) -> float:
	var t := teks.strip_edges().to_lower()
	if t.begins_with("belok") or t.begins_with("berbelok") or t.begins_with("turn") or t.begins_with("bear"):
		var kiri := t.contains("kiri") or t.contains("left")
		var kanan := t.contains("kanan") or t.contains("right")
		if kiri != kanan:
			return -90.0 if kiri else 90.0
	if t.begins_with("lurus") or t.begins_with("terus lurus") or t.begins_with("continue straight"):
		return 0.0
	return NAN


func total() -> float:
	return panjang[-1]


## Titik pada jarak tertentu dari awal rute.
func pada(di: float) -> Vector2:
	if di <= 0.0:
		return titik[0]
	if di >= total():
		return titik[-1]
	var i := maxi(1, panjang.bsearch(di))
	var ruas := panjang[i] - panjang[i - 1]
	return titik[i - 1].lerp(titik[i], (di - panjang[i - 1]) / maxf(ruas, 1e-6))


## Titik yang dirata-rata sepanjang rute, supaya jalur melengkung halus di sudut.
func halus(di: float, dari := 0.0, sampai := INF) -> Vector2:
	var jumlah := Vector2.ZERO
	for k in range(-2, 3):
		jumlah += pada(clampf(di + k * 0.6, dari, minf(sampai, total())))
	return jumlah / 5.0


func arah(di: float) -> Vector2:
	var d := pada(di + 0.8) - pada(di - 0.8)
	return d.normalized() if d.length() > 0.01 else Vector2(0, 1)


func langkah_berikut(progres: float) -> Dictionary:
	for i in range(1, langkah.size()):
		if langkah[i]["di"] > progres + LANGKAH_SELESAI:
			return langkah[i]
	return langkah[-1]


## Memutar seluruh rute terhadap titik awal. Dipakai agar simulasi di kamera dimulai ke arah pandang.
func putar(radian: float) -> void:
	for i in titik.size():
		titik[i] = titik[i].rotated(radian)
	tujuan = tujuan.rotated(radian)


## Arah kompas (derajat, 0 = utara, 90 = timur) dari sebuah vektor timur/utara.
static func arah_kompas(v: Vector2) -> float:
	return fposmod(rad_to_deg(atan2(v.x, v.y)), 360.0)


## Titik peta (timur, utara) ke dunia Godot (x timur, y atas, z selatan).
static func ke_dunia(p: Vector2, tinggi := 0.0) -> Vector3:
	return Vector3(p.x, tinggi, -p.y)


static func teks_jarak(meter: float) -> String:
	if meter >= 1000.0:
		return ("%.1f km" % (meter / 1000.0)).replace(".", ",")
	return "%d m" % maxi(0, roundi(meter))


static func teks_waktu(detik: float) -> String:
	var menit := maxi(1, ceili(detik / 60.0))
	if menit >= 60:
		return "%d jam %d menit" % [menit / 60, menit % 60]
	return "%d menit" % menit
