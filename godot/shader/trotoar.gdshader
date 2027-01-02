shader_type spatial;
// Ubin trotoar. UV dalam meter.
uniform vec3 warna : source_color = vec3(0.30, 0.31, 0.40);

void fragment() {
	vec2 p = UV / vec2(0.85, 0.85);
	vec2 tepi = abs(fract(p) - 0.5);
	vec2 lebar = fwidth(p) + 0.02;
	vec2 g = smoothstep(vec2(0.5) - lebar, vec2(0.5), tepi) * clamp(0.06 / lebar, 0.0, 1.0);
	float beda = fract(sin(dot(floor(p), vec2(12.9898, 78.233))) * 43758.5453) * 0.16;
	ALBEDO = warna * (0.86 + beda) * (1.0 - 0.45 * max(g.x, g.y));
	ROUGHNESS = 0.75;
}
