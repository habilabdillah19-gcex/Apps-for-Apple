extends Node3D
## Lingkar di kaki pemakai: utuh bila posisi baik, putus-putus dan lebar bila posisi meragukan.


func atur(baik: bool, arah_kompas: float) -> void:
	rotation.y = -deg_to_rad(arah_kompas)
	$Model/Cahaya.visible = baik
	$Model/Lingkar.visible = baik
	$Model/CahayaLemah.visible = not baik
	$Model/LingkarLemah.visible = not baik


func warnai(tepi: Material, tepi_lemah: Material) -> void:
	($Model/Lingkar as MeshInstance3D).set_surface_override_material(0, tepi)
	($Model/LingkarLemah as MeshInstance3D).set_surface_override_material(0, tepi_lemah)
