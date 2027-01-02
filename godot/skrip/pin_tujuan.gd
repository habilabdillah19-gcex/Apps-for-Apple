extends Node3D
## Pin tujuan dengan tiang cahaya. Setelah tiba, lingkar besar di tanah ikut menyala.


func atur(mata: Vector3, tiba: bool, detik: float) -> void:
	var ke_mata := Vector3(mata.x - global_position.x, 0.0, mata.z - global_position.z)
	var jarak := ke_mata.length()
	var ukuran := 1.35 if tiba else maxf(1.1, 0.85 + 0.07 * jarak)
	scale = Vector3.ONE * ukuran
	var tinggi := 0.42 + 0.05 * sin(PI * detik)
	var arah := ke_mata / jarak if jarak > 0.01 else Vector3.BACK
	$Model/Badan.position.y = tinggi
	$Model/Mata.position = arah * 0.20 + Vector3.UP * (tinggi + 0.68)
	$Model/Mata.scale = Vector3.ONE * 0.15
	$Model/CahayaTiba.visible = tiba
	$Model/LingkarTiba.visible = tiba
	var menghadap := Basis(Vector3.UP, atan2(arah.x, arah.z)).scaled_local(Vector3(1.0, (14.0 if tiba else 30.0) / ukuran, 1.0))
	$Model/Tiang.transform = Transform3D(menghadap, -arah * 0.10)
	$Model/TiangInti.transform = Transform3D(menghadap, -arah * 0.05)


## Titik teratas pin di dunia, tempat nama tujuan menempel.
func puncak() -> Vector3:
	return global_position + Vector3.UP * (($Model/Badan.position.y as float) + 0.98) * scale.y
