// City lights through a wet window.
vec3 lights(vec2 p, float blur) {
  vec3 col = mix(uB, uA, p.y * 0.5 + 0.5) * 0.05;
  for (int k = 0; k < 3; k++) {
    float n = 1.6 + 0.9 * float(k); vec2 g = p * n + vec2(uTravel * 0.05 * float(k + 1), float(k) * 3.7) + uSeed.xy * 30.0, id = floor(g);
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
      vec2 c = id + vec2(x, y); float h = hash(c + float(k) * 40.0); if (h < 0.45) continue;
      vec2 o = c + 0.5 + (vec2(hash(c + 3.0), hash(c + 7.0)) - 0.5) * 0.7 - g;
      float R = 0.30 + 0.26 * hash(c + 11.0), r = length(o);
      float disc = smoothstep(R, R - 0.05 - blur * 0.2, r) * (0.55 + 0.45 * smoothstep(R * 0.4, R, r));
      float beat = pulse(fract(uBeat + h * 4.0), 1.8);
      col += (h < 0.68 ? uA : h < 0.88 ? uB : uC) * disc * (0.16 + 0.45 * beat);
    }
  }
  return col;
}
vec2 drops(vec2 p, float n, float t, out float m) {
  vec2 g = p * vec2(n, n * 0.55); float idx = floor(g.x);
  g.y += t * (0.6 + 0.9 * hash(vec2(idx, n))) + hash(vec2(idx, n + 5.0)) * 9.0;
  vec2 id = floor(g), f = fract(g) - 0.5; float h = hash(id + n);
  f.x -= (h - 0.5) * 0.5 + 0.08 * sin(g.y * 7.0 + h * 9.0);
  float q = fract(t * 0.6 + h); f.y -= (0.5 - q) * 0.6;
  vec2 e = f / vec2(1.0, 0.55); float R = 0.10 + 0.13 * h, r = length(e);
  m = smoothstep(R, R * 0.75, r) * step(0.35, h);
  float tr = smoothstep(R * 0.55, 0.0, abs(e.x)) * step(0.0, e.y) * smoothstep(0.75, 0.0, e.y) * step(0.35, h);
  float bead = smoothstep(0.07, 0.04, length(vec2(e.x, (fract(e.y * 5.0) - 0.5) * 0.22))) * tr;
  m = max(m, bead * 0.8);
  return e * m * 3.2;
}
vec3 scene(vec2 p) {
  float t = uTravel * 0.22, m1, m2, m3;
  vec2 o = drops(p, 3.2, t, m1) + drops(p + 3.3, 6.0, t * 1.3, m2) * 0.7;
  vec2 g = p * 15.0, id = floor(g), f = fract(g) - 0.5 - (vec2(hash(id), hash(id + 4.0)) - 0.5) * 0.5;
  float R = 0.26 * hash(id + 8.0) * step(0.3, hash(id + 9.0)); m3 = smoothstep(R, R * 0.7, length(f)) * step(0.01, R); o += f * m3 * 2.0;
  float m = clamp(m1 + m2 + m3, 0.0, 1.0);
  vec3 col = lights(p, 0.6) * (1.0 - 0.25 * m);
  col = mix(col, lights(p * 0.6 - o * 0.9, 0.0) * 1.6 + uC * pow(max(0.0, dot(normalize(vec3(-o, 0.9)), normalize(vec3(-0.5, 0.7, 0.55)))), 22.0) * 0.6 * m, m);
  return uBg + col * 1.7;
}
