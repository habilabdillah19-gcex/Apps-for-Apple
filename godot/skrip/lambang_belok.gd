extends Node3D
## Lencana bundar arah belok dengan jarak di bawahnya. Selalu menghadap pemakai.

@onready var _kiri: MeshInstance3D = $Model/Kiri
@onready var _kanan: MeshInstance3D = $Model/Kanan
@onready var _lurus: MeshInstance3D = $Model/Lurus
@onready var _cincin: MeshInstance3D = $Model/Cincin
@onready var _cincin_luar: MeshInstance3D = $Model/CincinLuar
@onready var _jarak: MeshInstance3D = $Jarak


## sudut: 90 = kanan, -90 = kiri, 0 = lurus.
func atur(sudut: float, teks: String, detik: float) -> void:
	_kiri.visible = sudut < 0.0
	_kanan.visible = sudut > 0.0
	_lurus.visible = sudut == 0.0
	var huruf: TextMesh = _jarak.mesh
	if huruf.text != teks:
		huruf.text = teks
	var denyut := 0.5 + 0.5 * sin(TAU * detik * 0.6)
	_cincin_luar.scale = Vector3.ONE * (1.0 + 0.07 * denyut)
	for tanda in [_kiri, _kanan, _lurus]:
		tanda.scale = Vector3.ONE * (1.0 + 0.03 * denyut)


func warnai(inti: Material, tepi: Material) -> void:
	_cincin.set_surface_override_material(0, inti)
	for bagian: MeshInstance3D in [_kiri, _kanan, _lurus, _cincin_luar, _jarak]:
		bagian.material_override = tepi
