@tool
extends EditorPlugin

var _ekspor: EksporMapAR


func _enter_tree() -> void:
	_ekspor = EksporMapAR.new()
	add_export_plugin(_ekspor)


func _exit_tree() -> void:
	remove_export_plugin(_ekspor)
	_ekspor = null


class EksporMapAR extends EditorExportPlugin:
	func _get_name() -> String:
		return "MapAR"

	func _supports_platform(platform: EditorExportPlatform) -> bool:
		return platform is EditorExportPlatformAndroid

	func _get_android_libraries(_platform: EditorExportPlatform, debug: bool) -> PackedStringArray:
		return PackedStringArray(["mapar/bin/mapar-debug.aar" if debug else "mapar/bin/mapar-release.aar"])

	## Sama dengan daftar di android-mapar/build.gradle.
	func _get_android_dependencies(_platform: EditorExportPlatform, _debug: bool) -> PackedStringArray:
		return PackedStringArray([
			"com.google.ar:core:1.58.0",
			"com.google.android.gms:play-services-location:21.3.0",
			"org.maplibre.gl:android-sdk:11.8.0",
			"com.google.android.filament:filament-android:1.75.0",
			"com.squareup.okhttp3:okhttp:4.12.0",
		])
