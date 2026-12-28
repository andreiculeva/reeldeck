// Lightning between two poles. Every kick strikes a new path.
float bolt(vec2 p, float seed, float rough) {
  float x = p.x * 2.2;
  float env = smoothstep(-1.45, -0.9, p.x) * smoothstep(1.45, 0.9, p.x);
  float y = 0.0, a = 0.42;
  for (int i = 0; i < 6; i++) { y += a * (noise(vec2(x, seed * 17.0 + float(i) * 3.0)) - 0.5); x *= 2.1; a *= rough; }
  return abs(p.y - y * env * 1.6);
}
vec3 scene(vec2 p) {
  p = rot(floor(uSeed.x * 4.0) * PI * 0.25) * p;
  float b = floor(uBeat * 2.0), f = fract(uBeat * 2.0);
  vec3 col = uB * 0.05 * fbm(p * 2.0 + uTravel * 0.1);
  int n = 2 + int(uSeed.y * 4.0);
  for (int i = 0; i < n; i++) {
    float fi = float(i);
    vec2 q = p - vec2(0.0, (fi - float(n - 1) * 0.5) * 0.30 * step(0.4, uSeed.z));
    // Two strikes overlap, so one fades while the next grows
    float d0 = bolt(q, hash(vec2(b, fi)) + uTravel * 0.02, 0.56), d1 = bolt(q, hash(vec2(b - 1.0, fi)) + uTravel * 0.02, 0.56);
    float a0 = smoothstep(0.0, 0.2, f) * step(0.25, hash(vec2(b, fi + 9.0))), a1 = (1.0 - f) * step(0.25, hash(vec2(b - 1.0, fi + 9.0)));
    float l = a0 * (0.010 / (d0 + 0.004)) + a1 * (0.010 / (d1 + 0.004));
    float halo = a0 * exp(-d0 * 7.0) + a1 * exp(-d1 * 7.0);
    vec3 c = mod(fi, 2.0) < 1.0 ? uA : uB;
    col += (mix(c, uC, 0.65) * min(l, 2.4) * 0.75 + c * halo * 0.32) * (0.45 + 1.0 * uKick + 0.4 * uHat);
  }
  for (float s = -1.0; s < 2.0; s += 2.0) {
    float d = length(p - vec2(1.35 * s, 0.0));
    col += mix(uA, uC, 0.4) * exp(-d * 6.0) * (0.5 + 1.2 * uKick) + uC * smoothstep(0.075, 0.06, d) * 0.6;
  }
  return uBg + col;
}
