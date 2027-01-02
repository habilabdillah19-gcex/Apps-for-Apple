extends Node3D
## Satu panah lantai. Badan panah melayang; cahaya dan bayangannya tetap di tanah.

@onready var _badan: Array[Node3D] = [$Model/Kaca, $Model/Inti, $Model/Tepi]


func angkat(tinggi: float) -> void:
	for bagian in _badan:
		bagian.position.y = tinggi


func warnai(inti: Material, tepi: Material) -> void:
	($Model/Inti as MeshInstance3D).set_surface_override_material(0, inti)
	($Model/Tepi as MeshInstance3D).set_surface_override_material(0, tepi)
