// Petals opening layer by layer.
vec3 bloom(vec2 p, float h, float open, float px) {
  vec3 col = vec3(-1.0);
  float n = 5.0 + floor(h * 5.0);
  for (int i = 0; i < 7; i++) {
    float k = float(i) / 6.0;                          // outer to inner
    float R = mix(1.0, 0.24, k) * (0.72 + 0.28 * smoothstep(0.0, 1.0, open * 1.8 - k * 0.8));
    float a = atan(p.y, p.x) + float(i) * PI / n + 0.14 * sin(uBeat * PI / 8.0 + k * 3.0) + uTravel * 0.02 * (h - 0.5);
    float r = length(p), s = PI / n;
    float w = mod(a + s, 2.0 * s) - s;
    vec2 q = r * vec2(cos(w), sin(w)) / R;
    float half_ = 0.43 * pow(max(0.0, sin(PI * clamp(q.x, 0.0, 1.0))), 0.75) * (1.0 + 0.35 * q.x) * 6.0 / n;
    float d = abs(q.y) - half_;
    d = max(d, q.x - 1.0);
    float m = smoothstep(px / R, -px / R, d);
    if (m <= 0.0) continue;
    float vein = 0.85 + 0.15 * sin(q.y / max(half_, 0.05) * 9.0);
    float shade = (0.16 + 0.75 * q.x * q.x) * vein * (0.62 + 0.38 * smoothstep(half_, half_ * 0.3, abs(q.y)));
    float side = 0.80 + 0.35 * sin(a + 0.8);
    vec3 c = mix(uA, uB, k * 0.9 * step(0.5, h) + 0.15 * q.x);
    c = mix(c, uC, 0.30 * smoothstep(0.75, 1.0, q.x));
    vec3 pc = c * shade * side * (0.75 + 0.7 * pulse(fract(uBeat - k * 0.5), 2.0));
    col = m > 0.99 || col.x >= 0.0 ? mix(max(col, 0.0), pc, m) : pc * m;
  }
  float r = length(p), core = 0.115 + 0.02 * uKick;
  float seeds = 0.5 + 0.5 * sin(r * 160.0) * sin(atan(p.y, p.x) * 13.0 + r * 60.0);
  vec3 cc = mix(uC, uA, 0.25) * (0.35 + 0.75 * seeds) * (0.7 + 0.9 * uKick);
  return mix(col, cc, smoothstep(core + px, core - px, r));
}
vec3 scene(vec2 p) {
  float px = pix();
  float sw = 0.55 + 0.45 * sin(uBeat * PI / 8.0 - 0.5 * PI + uSeed.w * 2.0);
  vec3 bg = mix(uB, uA, 0.3) * (0.03 + 0.10 * fbm(p * 1.4 + 3.0));
  if (uSeed.x < 0.5) {
    vec3 c = bloom(p / mix(0.95, 1.35, uSeed.y), uSeed.z, 0.35 + 0.65 * sw, px);
    return uBg + (c.x < 0.0 ? bg : c) * 1.5;
  }
  vec3 col = bg;
  for (int k = 0; k < 2; k++) {
    float n = k == 0 ? 1.5 : 1.0;
    vec2 g = p * n + vec2(k == 0 ? 0.3 : 0.0, uTravel * 0.03 * float(k + 1)) + uSeed.yz * 9.0;
    g.x += 0.5 * mod(floor(g.y), 2.0);
    vec2 id = floor(g);
    float h = hash(id + float(k) * 50.0);
    vec2 q = (fract(g) - 0.5) * 2.0;
    vec3 c = bloom(rot(h * 6.0) * q * (1.02 + 0.5 * hash(id + 6.0)), h, 0.4 + 0.6 * (0.5 + 0.5 * sin(uBeat * PI / 4.0 + h * 6.0)), px * n * 2.0);
    if (c.x >= 0.0) col = c * (k == 0 ? 0.35 : 1.0); else if (k == 1) col *= 0.8;
  }
  return uBg + col * 1.5;
}
