extends Control

var groups: Dictionary = {}
var palette: Dictionary = {}
var angle := 0.0
var tilt := 0.0
var zoom := 1.0
var offset := Vector2.ZERO
var extent := 1.0
var center := Vector3.ZERO
var title := "Contoh pit • data sintetis"
var host
var mode: Button
var hidden_layers: Dictionary = {}
var menu: MenuButton
var total := 0

func _ready():
    if Engine.has_singleton("AndroidRuntime"):
        host = Engine.get_singleton("AndroidRuntime").getActivity()
        var file := FileAccess.open(str(host.studioFile()), FileAccess.READ)
        if file:
            var data = JSON.parse_string(file.get_as_text())
            if data is Array and not data.is_empty():
                title = "Desain aktif • tampilan lokal"
                for item in data:
                    var pts := PackedVector3Array()
                    for i in range(0,item[2].size(),3):
                        pts.append(Vector3(item[2][i],item[2][i+1],item[2][i+2]))
                    groups[item[0]] = pts
                    palette[item[0]] = Color.from_string("#"+item[1],Color.WHITE)
    if groups.is_empty():
        demo()
    var bounds := AABB()
    var first := true
    for layer in groups:
        total += int(groups[layer].size()/2.0)
        for p in groups[layer]:
            if first:
                bounds = AABB(p,Vector3.ZERO)
                first = false
            bounds = bounds.expand(p)
    center = bounds.get_center()
    print("MINING_STUDIO_READY ",total)
    if OS.has_feature("android"):
        verify_frame.call_deferred()
    extent = maxf(1.0,bounds.size.length())
    var row := HBoxContainer.new()
    add_child(row)
    row.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_WIDE)
    row.offset_top = -104
    row.offset_bottom = -36
    row.offset_left = 12
    row.offset_right = -12
    for label in ["Peta","3D","−","+","Fit","Layer","Tutup"]:
        var btn: Button = MenuButton.new() if label=="Layer" else Button.new()
        btn.text = label
        btn.size_flags_horizontal = Control.SIZE_EXPAND_FILL
        btn.add_theme_font_size_override("font_size",18)
        row.add_child(btn)
        if label=="Layer":
            menu = btn as MenuButton
            for layer in groups:
                var id := menu.get_popup().item_count
                menu.get_popup().add_check_item(layer,id)
                menu.get_popup().set_item_checked(id,true)
            menu.get_popup().id_pressed.connect(toggle)
        else:
            btn.pressed.connect(action.bind(label))
    queue_redraw()

func demo():
    for group in ["Crest","Toe","Ramp"]:
        var points := PackedVector3Array()
        for k in range(6):
            var last: Vector3
            for i in range(81):
                var a := 0.28 + i*5.7/80
                var r := 90.0-k*9.0-(5.0 if group=="Toe" else 0.0)
                var p := Vector3(r*cos(a)+5*sin(2*a),r*1.42*sin(a),50.0-k*8.0-(8 if group=="Toe" else 0))
                if group=="Ramp":
                    if k>1: break
                    var t := i/80.0
                    p = Vector3(92-55*t, 27-48*t+6*k,50-48*t)
                if i>0:
                    points.append(last)
                    points.append(p)
                last=p
        groups[group]=points
    palette={"Crest":Color("5be0cf"),"Toe":Color("ffca6d"),"Ramp":Color("9cec88")}

func action(key):
    match key:
        "Peta": tilt=0.0; angle=0.0
        "3D": tilt=0.85; angle=-0.32
        "+": zoom=minf(zoom*1.35,40)
        "−": zoom=maxf(zoom/1.35,0.15)
        "Fit": zoom=1.0; offset=Vector2.ZERO
        "Tutup": get_tree().quit()
    queue_redraw()

func toggle(id):
    var layer = groups.keys()[id]
    hidden_layers[layer]=not hidden_layers.get(layer,false)
    menu.get_popup().set_item_checked(id,not hidden_layers[layer])
    queue_redraw()

func _gui_input(e):
    if e is InputEventMouseButton and e.pressed:
        if e.button_index==MOUSE_BUTTON_WHEEL_UP: action("+")
        if e.button_index==MOUSE_BUTTON_WHEEL_DOWN: action("−")
    if e is InputEventMouseMotion and e.button_mask & MOUSE_BUTTON_MASK_LEFT:
        if tilt>0:
            angle+=e.relative.x*0.01
            tilt=clampf(tilt+e.relative.y*0.008,0.05,1.53)
        else:
            offset+=e.relative
        queue_redraw()

func _draw():
    sync_software.call_deferred()
    draw_rect(Rect2(Vector2.ZERO,size),Color("101d22"))
    var mid:=size*0.5+offset
    var scale_factor:=minf(size.x-34,size.y-265)/extent*zoom
    var font:=ThemeDB.fallback_font
    for k in range(-16,17):
        var color:=Color("1a2b30")
        draw_line(Vector2(0,mid.y+k*52),Vector2(size.x,mid.y+k*52),color)
        draw_line(Vector2(mid.x+k*52,0),Vector2(mid.x+k*52,size.y),color)
    for layer in groups:
        if hidden_layers.get(layer,false):continue
        var screen:=PackedVector2Array()
        for pt in groups[layer]:
            var local:Vector3=pt-center
            var rotated:=Vector2(local.x,-local.y).rotated(angle)
            rotated.y=rotated.y*cos(tilt)-local.z*sin(tilt)
            screen.append(mid+rotated*scale_factor)
        if screen.size()>1:draw_multiline(screen,palette[layer],1.8,true)
    draw_rect(Rect2(0,0,size.x,125),Color("101d22"))
    draw_string(font,Vector2(22,49),"Mining.AR   /   Studio",0,-1,27,Color("7fe8d2"))
    draw_string(font,Vector2(22,83),title,0,-1,19)
    draw_string(font,Vector2(22,111),str(total)+" segmen   •   "+("Geser untuk memutar" if tilt>0 else "Geser untuk melihat peta"),0,-1,17,Color("b2cace"))

# A successful data load alone does not guarantee a working GPU canvas.
func verify_frame():
    await RenderingServer.frame_post_draw
    var image := get_viewport().get_texture().get_image()
    if image == null or image.is_empty():
        return
    image.resize(160,240,Image.INTERPOLATE_BILINEAR)
    var base := image.get_pixel(1,1)
    for y in range(4,236):
        for x in range(1,159):
            var c := image.get_pixel(x,y)
            if absf(c.g-base.g)>0.26:
                print("MINING_FRAME_VISIBLE")
                return

# Software Vulkan on emulators may fail to present the rendered surface.
# Mirror only changed frames. Normal GPUs keep their direct rendering path.
var mirror_pending := false
func sync_software():
    if mirror_pending or host == null or not RenderingServer.get_video_adapter_name().to_lower().contains("swiftshader"):
        return
    mirror_pending = true
    await RenderingServer.frame_post_draw
    var image := get_viewport().get_texture().get_image()
    if image != null and not image.is_empty():
        if image.save_png(str(host.frameFile())) == OK:
            host.presentSoftwareFrame()
    mirror_pending = false
