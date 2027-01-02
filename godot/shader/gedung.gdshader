shader_type spatial;
// Gedung malam: jendela menyala dihitung dari ukuran kotak, tanpa tekstur.
uniform vec3 dinding : source_color = vec3(0.12, 0.13, 0.22);
uniform vec3 hangat : source_color = vec3(1.0, 0.78, 0.50);
uniform vec3 dingin : source_color = vec3(0.40, 0.80, 0.95);
varying vec3 meter;
varying vec3 sisi;
varying flat float benih;

float acak(vec2 p) {
	return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void vertex() {
	meter = VERTEX * vec3(length(MODEL_MATRIX[0].xyz), length(MODEL_MATRIX[1].xyz), length(MODEL_MATRIX[2].xyz));
	sisi = abs(NORMAL);
	benih = floor(MODEL_MATRIX[3].x * 3.0) + floor(MODEL_MATRIX[3].z * 5.0);
}

void fragment() {
	ALBEDO = dinding;
	ROUGHNESS = 0.6;
	if (sisi.y < 0.5) {
		vec2 p = vec2(sisi.x > 0.5 ? meter.z : meter.x, meter.y) / vec2(1.9, 3.0);
		vec2 lebar = fwidth(p);
		vec2 d = abs(fract(p) - 0.5);
		vec2 k = 1.0 - smoothstep(vec2(0.27, 0.24) - lebar, vec2(0.27, 0.24) + lebar, d);
		float n = acak(floor(p) + mod(benih, 97.0));
		float jauh = clamp(1.0 - max(lebar.x, lebar.y) * 1.5, 0.0, 1.0);
		float nyala = step(0.62, n) * k.x * k.y;
		EMISSION = mix(vec3(0.05), mix(dingin, hangat, step(0.75, n)) * nyala * (0.25 + 0.5 * fract(n * 17.0)), jauh);
		ALBEDO = mix(ALBEDO, vec3(0.03, 0.04, 0.07), k.x * k.y * jauh);
	}
}
