// Black water with a light on the horizon.
float sea(vec2 p, float t) { float h = 0.0, a = 0.5; for (int i = 0; i < 4; i++) { p = rot(1.1) * p * 1.55; vec2 w = p + vec2(t, -t * 0.6); float s = 1.0 - abs(sin(w.x + 0.9 * noise(w * 0.7))); h += a * s * s; a *= 0.45; t *= 1.25; } return h; }
vec3 scene(vec2 p) {
  float hz = 0.12 + 0.25 * (uSeed.x - 0.3), y = p.y - hz, px = pix(), t = uTravel * 0.42; p.x += 0.02 * sin(uBeat * PI * 0.25); vec2 s = p - vec2((uSeed.y - 0.5) * 1.2, hz + mix(0.05, 0.42, uSeed.z)); float R = mix(0.16, 0.36, uSeed.w), r = length(s);
  vec3 sky = mix(uA, uB, smoothstep(0.0, 0.9, y)) * 0.28 * exp(-max(0.0, y) * 1.1) * (0.8 + 0.4 * fbm(vec2(p.x * 1.2 + t * 0.1, y * 6.0))); sky += mix(uA, uC, 0.55) * smoothstep(R + px, R - px, r) * (0.95 + 0.6 * uKick) + uA * exp(-max(0.0, r - R) * 4.5) * 0.30; if (y > 0.0) return uBg + sky;
  float z = 0.55 / (-y + 0.012); vec2 q = vec2(p.x * z, z) * 1.15; float h = sea(q, t), e = 0.02 + 0.010 * z; vec2 g = vec2(sea(q + vec2(e, 0), t) - h, sea(q + vec2(0, e), t) - h) / e; g *= (0.32 + 0.30 * uBass) * exp(-z * 0.05); vec3 n = normalize(vec3(-g.x, 1.0, -g.y)), v = normalize(vec3(p.x, y, 1.0)), rr = reflect(v, n); vec2 rp = vec2(rr.x, abs(rr.y)) / max(rr.z, 0.2); vec2 rs = rp - vec2(s.x * 0.0 + (uSeed.y - 0.5) * 1.2, mix(0.05, 0.42, uSeed.z));
  float fr = 0.06 + 0.94 * pow(1.0 - max(0.0, dot(n, -v)), 4.0); vec3 ref = mix(uA, uB, smoothstep(0.0, 0.9, rp.y)) * 0.30 * exp(-rp.y * 1.1) + mix(uA, uC, 0.55) * (smoothstep(R * 1.35, R * 0.6, length(rs)) * 1.8 + exp(-length(rs) * 3.0) * 0.25) * (0.8 + 0.8 * uKick); vec3 col = uB * 0.02 + uA * 0.05 * h * h + ref * fr * 1.4 + uC * smoothstep(0.62, 0.95, h) * 0.07 * exp(-z * 0.2);
  return uBg + mix(col, uA * 0.20, 1.0 - exp(-z * 0.035)) * 1.25;
}
