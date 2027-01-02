extends Node
## Adegan pertama. Di dalam aplikasi Map.AR, Godot menggambar lapisan AR di atas kamera.
## Di komputer (F5) yang tampil adalah pratinjau dengan jalan simulasi.


func _ready() -> void:
	var adegan := "res://adegan/lapisan_ar.tscn" if Engine.has_singleton("MapAR") else "res://adegan/utama.tscn"
	get_tree().change_scene_to_file.call_deferred(adegan)
