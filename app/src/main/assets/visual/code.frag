// Printed code: finder squares, bars and data that rewrite themselves.
float bit(vec2 id, float seed) { float b = uBeat * 0.5 + hash(id + 5.0) * 2.0; return mix(step(0.5, hash(id + seed + floor(b) * 7.0)), step(0.5, hash(id + seed + floor(b) * 7.0 + 7.0)), smoothstep(0.75, 1.0, fract(b))); }
vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 1.0) * p; float n = mix(0.75, 1.5, uSeed.y); vec2 g = p * n + uSeed.zw * 20.0 + vec2(0.0, uTravel * 0.05), id = floor(g), q = fract(g);
  float h = hash(id), px = pix() * n; vec2 m = (q - 0.5) / 0.44 * 0.5 + 0.5; float in_ = step(0.0, min(m.x, m.y)) * step(max(m.x, m.y), 1.0);
  float ink = 0.0; vec3 c = h < 0.5 ? uA : h < 0.75 ? uB : mix(uC, uA, 0.2);
  if (h < 0.55) {
    float N = 21.0; vec2 k = floor(m * N), f = abs(fract(m * N) - 0.5); ink = bit(k + id * 50.0, 1.0) * smoothstep(0.50, 0.50 - px * N, max(f.x, f.y));
    for (int i = 0; i < 3; i++) { vec2 o = i == 0 ? vec2(0.0, N - 7.0) : i == 1 ? vec2(0.0) : vec2(N - 7.0); vec2 r = abs(k - o - 3.0); float d = max(r.x, r.y); if (d < 4.5) ink = d < 1.5 || (d > 2.5 && d < 3.5) ? 1.0 : 0.0; }
  } else if (h < 0.80) {
    float N = 58.0, k = floor(m.x * N); ink = bit(vec2(k, id.x), 3.0) * step(0.16, m.y); vec2 t = vec2(m.x * 30.0, m.y * 46.0); if (m.y < 0.13 && m.y > 0.02) ink = bit(floor(t) + 300.0, 9.0) * step(0.2, fract(t.x));
    float scan = exp(-abs(m.y - (0.5 + 0.45 * sin(uBeat * PI * 0.5))) * 60.0); c = mix(c, uC, scan); ink = max(ink, scan * 0.8);
  } else {
    float r = length(m - 0.5) * 2.0, a = atan(m.y - 0.5, m.x - 0.5) / (2.0 * PI) + 0.5 + stepBeat(2.0) * 0.0625 * sign(h - 0.9), k = floor(r * 11.0), w = floor(a * (6.0 + k * 5.0));
    ink = r < 1.0 ? (k < 1.0 ? 1.0 : k < 2.0 ? 0.0 : bit(vec2(w, k) + 90.0, h * 50.0) * step(0.12, fract(r * 11.0))) : 0.0;
  }
  float inv = step(0.5, hash(id + 31.0)), beat = 0.75 + 0.7 * pulse(fract(uBeat + h), 2.0);
  vec3 paper = inv > 0.5 ? c * 0.85 * beat : uBg + c * 0.03, pen = inv > 0.5 ? uBg : c * beat;
  return uBg + mix(uA * 0.012, mix(paper, pen, ink), in_);
}
