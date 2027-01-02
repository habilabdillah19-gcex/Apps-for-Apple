extends SceneTree
## Uji otomatis tanpa layar:
##   godot --headless --path . --script res://uji/uji.gd

var _gagal := 0
var _jumlah := 0


func cek(benar: bool, pesan: String) -> void:
	_jumlah += 1
	if not benar:
		_gagal += 1
		printerr("GAGAL: ", pesan)


func dekat(a: float, b: float, batas: float, pesan: String) -> void:
	cek(absf(a - b) <= batas, "%s: %s, seharusnya %s" % [pesan, a, b])


func _initialize() -> void:
	uji_rute()
	uji_rute_tanpa_langkah()
	uji_rute_rusak()
	uji_kompas()
	await uji_perjalanan()
	await uji_iklan()
	await uji_iklan_aplikasi()
	await uji_lapisan()
	print("%d pemeriksaan, %d gagal" % [_jumlah, _gagal])
	quit(1 if _gagal > 0 else 0)


func uji_rute() -> void:
	var r := Rute.dari_file("res://data/rute_contoh.geojson")
	cek(r != null, "rute contoh terbaca")
	dekat(r.total(), 185.6, 0.3, "panjang rute")
	cek(r.langkah.size() == 4, "empat langkah")
	dekat(r.langkah[1]["sudut"], 90.0, 0.0, "belokan pertama ke kanan")
	dekat(r.langkah[2]["sudut"], -90.0, 0.0, "belokan kedua ke kiri")
	dekat(Rute.arah_kompas(r.arah(5.0)), 2.5, 2.0, "awal rute ke utara")
	dekat(Rute.arah_kompas(r.arah(90.0)), 90.0, 1.0, "sesudah belok kanan ke timur")
	cek(r.pada(-5.0) == r.titik[0] and r.pada(9999.0) == r.titik[-1], "di luar rute tetap di ujung")
	cek(r.langkah_berikut(r.langkah[1]["di"] - 4.0) == r.langkah[1], "belokan masih tampil 4 m sebelumnya")
	cek(r.langkah_berikut(r.langkah[1]["di"] - 2.0) == r.langkah[2], "langkah selesai 3 m sebelum tikungan")
	# Titik di sepanjang rute harus berjarak sama dengan selisih jaraknya.
	var di := 0.0
	while di < r.total() - 1.0:
		cek(r.pada(di).distance_to(r.pada(di + 1.0)) <= 1.001, "loncatan rute di %s" % di)
		di += 1.0
	var kanan := r.pada(40.0)
	r.putar(-PI / 2.0)
	dekat(r.pada(40.0).distance_to(Vector2(kanan.y, -kanan.x)), 0.0, 0.01, "putar searah jarum jam")


func uji_rute_tanpa_langkah() -> void:
	# Ke utara 100 m, ke barat 100 m, lalu ke utara 100 m. Bentuk ekspor umum tanpa langkah.
	var d := 100.0 / Rute.METER_PER_DERAJAT
	var r := Rute.dari_json(JSON.stringify({"type": "LineString", "coordinates": [[0, 0], [0, 0], [0, d], [-d, d], [-d, 2 * d]]}))
	cek(r != null, "LineString polos terbaca")
	dekat(r.total(), 300.0, 0.5, "panjang tanpa titik kembar")
	cek(r.langkah.size() == 4, "dua belokan ditemukan, dapat %d langkah" % r.langkah.size())
	if r.langkah.size() == 4:
		dekat(r.langkah[1]["sudut"], -90.0, 0.0, "belok kiri")
		dekat(r.langkah[1]["di"], 100.0, 1.5, "letak belok kiri")
		dekat(r.langkah[2]["sudut"], 90.0, 0.0, "belok kanan")
		dekat(r.langkah[2]["di"], 200.0, 1.5, "letak belok kanan")


func uji_rute_rusak() -> void:
	print("(pesan galat di bawah ini memang diharapkan)")
	for isi in ["", "{", "[]", "{\"type\":\"Point\",\"coordinates\":[0,0]}", "{\"type\":\"LineString\",\"coordinates\":[[0,0]]}", "{\"type\":\"LineString\",\"coordinates\":[[0,0],[0,0]]}", "{\"type\":\"FeatureCollection\",\"features\":[]}"]:
		cek(Rute.dari_json(isi) == null, "rute rusak ditolak: " + isi)


func uji_kompas() -> void:
	dekat(PitaKompas.selisih(10.0, 350.0), 20.0, 0.001, "selisih melewati utara")
	dekat(PitaKompas.selisih(350.0, 10.0), -20.0, 0.001, "selisih melewati utara ke kiri")
	cek(Rute.teks_jarak(1234.0) == "1,2 km" and Rute.teks_jarak(48.4) == "48 m", "tulisan jarak")


## Menjalankan layar utama dari awal sampai tiba dan memeriksa benda AR di sepanjang jalan.
func uji_perjalanan() -> void:
	var u: Node = load("res://adegan/utama.tscn").instantiate()
	root.add_child(u)
	await process_frame
	await process_frame
	cek(u.kota.get_child_count() > 5, "kota terbentuk")
	cek(not u.berjalan and u.dunia._jalur.visible, "jalur cahaya tampil saat berhenti")
	u._jalan(true)
	var lihat_lambang := false
	var lihat_pin := false
	for i in 400:
		if u.tiba:
			break
		u._process(0.5)
		var terlihat := 0
		for p: Node3D in u.dunia._panah:
			if p.visible:
				terlihat += 1
				var depan: float = (p.position - u.kamera.position).length()
				cek(depan > 1.8 and depan < 21.5, "panah %s m dari pemakai pada %s" % [depan, u.progres])
		if u.rute.total() - u.progres > 25.0:
			cek(terlihat >= 7, "panah terlihat %d pada %s" % [terlihat, u.progres])
		if u.dunia.lambang.visible:
			lihat_lambang = true
			var kanan: bool = u.dunia.lambang.get_node("Model/Kanan").visible
			cek(kanan == (u.rute.langkah_berikut(u.progres)["sudut"] > 0.0), "arah lambang pada %s" % u.progres)
			# Muka lambang (+z) menghadap kamera.
			var ke_mata: Vector3 = (u.kamera.position - u.dunia.lambang.position) * Vector3(1, 0, 1)
			cek(u.dunia.lambang.basis.z.normalized().dot(ke_mata.normalized()) > 0.99, "lambang menghadap pemakai")
		lihat_pin = lihat_pin or u.dunia.pin.visible
	cek(u.tiba and not u.berjalan, "tiba di tujuan")
	cek(lihat_lambang and lihat_pin, "lambang dan pin pernah tampil")
	cek(u.dunia.pin.visible and u.hud.get_node("%TibaAtas").visible, "tampilan tiba")
	u.ulang()
	u._process(0.1)
	cek(not u.tiba and u.progres == 0.0 and u.hud.get_node("%Bawah").visible, "ulang dari awal")
	u.lemah = true
	u._process(0.1)
	for p: Node3D in u.dunia._panah:
		cek(not p.visible or p.position.distance_to(u.kamera.position) > 25.0, "posisi lemah: panah di luar galat GPS")
	u.queue_free()
	await process_frame


func uji_iklan() -> void:
	var iklan: Node = root.get_node("Iklan")
	var u: Node = load("res://adegan/utama.tscn").instantiate()
	root.add_child(u)
	await process_frame
	var kejadian := []
	iklan.jalan_berubah.connect(func(b: bool) -> void: kejadian.append(b))
	iklan.sudah_tiba.connect(func() -> void: kejadian.append("tiba"))
	iklan.perjalanan_ditutup.connect(func() -> void: kejadian.append("tutup"))
	var bawah: int = u.hud.get_node("%Aman").get_theme_constant("margin_bottom")
	iklan.ruang_bawah = 50.0
	for nama in ["%Aman", "%AmanPeta"]:
		cek(u.hud.get_node(nama).get_theme_constant("margin_bottom") == bawah + 50, "HUD memberi tempat banner di " + nama)
	iklan.ruang_bawah = 0.0
	cek(u.hud.get_node("%Aman").get_theme_constant("margin_bottom") == bawah, "tempat banner dikembalikan")
	u._jalan(true)
	u._process(0.1)
	u.hud.akhiri_ditekan.emit()
	u._process(0.1)
	cek(kejadian == [true, false], "berhenti di tengah jalan bukan perjalanan selesai: %s" % [kejadian])
	u._jalan(true)
	for i in 400:
		u._process(0.5)
	u.hud.akhiri_ditekan.emit()
	cek(kejadian == [true, false, true, "tiba", false, "tutup"], "urutan kejadian iklan: %s" % [kejadian])
	u.queue_free()
	await process_frame


## Pengganti aplikasi Java untuk uji: nama method dan sinyalnya sama dengan MapArPlugin.java.
class AplikasiTiruan extends Object:
	signal jalan_berubah(nilai: bool)
	signal sudah_tiba
	signal perjalanan_ditutup
	var nama := PackedStringArray()
	var isi := PackedFloat32Array()
	var siap := []
	var ruang := []

	func daftar_mesh() -> PackedStringArray: return nama
	func bingkai() -> PackedFloat32Array: return isi
	func gambar_siap(lapisan: int) -> void: siap.append(lapisan)
	func sedang_navigasi() -> bool: return true
	func ruang_bawah(dp: float) -> void: ruang.append(dp)


func uji_iklan_aplikasi() -> void:
	var aplikasi := AplikasiTiruan.new()
	Engine.register_singleton("MapAR", aplikasi)
	var iklan: Node = load("res://iklan/iklan.gd").new()
	var kejadian := []
	iklan.jalan_berubah.connect(func(b: bool) -> void: kejadian.append(b))
	iklan.sudah_tiba.connect(func() -> void: kejadian.append("tiba"))
	iklan.perjalanan_ditutup.connect(func() -> void: kejadian.append("tutup"))
	root.add_child(iklan)
	aplikasi.jalan_berubah.emit(false)
	aplikasi.sudah_tiba.emit()
	aplikasi.perjalanan_ditutup.emit()
	cek(kejadian == [true, false, "tiba", "tutup"], "kejadian dari aplikasi sampai ke kode iklan: %s" % [kejadian])
	iklan.ruang_bawah = 50.0
	iklan.ruang_bawah = 50.0
	iklan.ruang_bawah = -1.0
	cek(aplikasi.ruang == [50.0, 0.0], "tempat banner diteruskan ke aplikasi: %s" % [aplikasi.ruang])
	iklan.queue_free()
	await process_frame
	Engine.unregister_singleton("MapAR")
	aplikasi.free()


## Bingkai contoh dibuat oleh android-mapar/checks/GodotPacketChecks.java, jadi kedua sisi diuji dengan data yang sama.
func uji_lapisan() -> void:
	var contoh: Dictionary = JSON.parse_string(FileAccess.get_file_as_string("res://uji/bingkai_contoh.json"))
	var aplikasi := AplikasiTiruan.new()
	aplikasi.nama = PackedStringArray(contoh["nama"])
	var l: Node = load("res://adegan/lapisan_ar.tscn").instantiate()
	root.add_child(l)
	l.pakai(aplikasi)
	l.set_process(false)
	cek(l._bentuk.size() == aplikasi.nama.size() and not l._bentuk.has(null), "semua model aplikasi ada di proyek")
	aplikasi.isi = PackedFloat32Array(contoh["bingkai"])
	for i in 4:
		l._process(0.016)
	cek(aplikasi.siap == [7], "aplikasi diberi tahu sekali: %s" % [aplikasi.siap])
	var terlihat := 0
	for n: MeshInstance3D in l.get_node("Benda").get_children():
		if n.visible:
			terlihat += 1
	var b := aplikasi.isi
	cek(terlihat == int(b[l.KEPALA + 1 + 2 * int(b[l.KEPALA])]), "semua benda tampil: %d" % terlihat)
	cek(l.get_node("Jalur").visible and l.get_node("Jalur").mesh.get_surface_count() == 1, "jalur cahaya")
	cek(l.kamera.position.is_equal_approx(Vector3(0, 1.45, 0)), "tinggi mata")
	dekat(rad_to_deg(2.0 * atan(l.kamera.size / 2.0 / l.kamera.near)), 65.0, 0.01, "sudut kamera")
	aplikasi.isi = PackedFloat32Array()
	l._process(0.016)
	for n: MeshInstance3D in l.get_node("Benda").get_children():
		cek(not n.visible, "benda hilang saat AR ditutup")
	cek(not l.get_node("Jalur").visible and Engine.max_fps == 10, "hemat daya saat AR tertutup")
	Engine.max_fps = 0
	OS.low_processor_usage_mode = false
	l.queue_free()
	await process_frame
	aplikasi.free()
