// Night drive.
vec3 scene(vec2 p) {
  float bend = 0.35 * sin(uBeat * PI / 32.0 + uSeed.x * 6.0), hz = 0.10 + 0.10 * (uSeed.y - 0.5);
  p = rot(-0.10 * bend) * p;
  float y = p.y - hz, px = pix(), z0 = uTravel * 3.2;
  vec3 col = mix(uB, uA, 0.4) * 0.16 * exp(-max(0.0, y) * 2.2);
  // Sun or moon low over the road
  vec2 s = p - vec2(-bend * 0.9, hz + 0.30);
  float R = 0.34, sd = length(s);
  float cut = uSeed.z < 0.5 ? smoothstep(0.35, 0.5, abs(fract(s.y * 11.0 + uBeat * 0.25) - 0.5) + 0.35 * smoothstep(-0.3, 0.25, s.y)) : 1.0;
  col += mix(uA, uC, 0.35 + 0.5 * s.y) * smoothstep(R + px, R - px, sd) * cut * (0.8 + 0.6 * uKick) + uA * exp(-max(0.0, sd - R) * 5.0) * 0.18;
  // Skyline
  for (int k = 0; k < 2; k++) {
    float n = k == 0 ? 9.0 : 5.0, x = p.x * n + float(k) * 7.0 + bend * 3.0 + uSeed.w * 40.0, id = floor(x);
    float h = 0.05 + (k == 0 ? 0.34 : 0.20) * pow(hash(vec2(id, float(k) + 3.0)), 2.0);
    if (y > 0.0 && y < h) {
      vec2 w = vec2(fract(x) * 5.0, y * (k == 0 ? 42.0 : 34.0));
      float on = step(0.62, hash(floor(w) + id * 13.0)) * step(0.25, fract(w.x)) * step(0.35, fract(w.y));
      col = uBg + uA * 0.02 + (hash(floor(w) + id) < 0.7 ? uB : uC) * on * (0.35 + 0.4 * uMid);
    }
  }
  if (y < 0.0) {
    float z = 0.42 / -y, wz = z + z0;
    float x = (p.x + bend * (1.0 / z - 0.0) * 0.0 - bend * 0.020 * z * z * 0.5) * z;
    float fog = exp(-z * 0.075), aa = fwidth(x) + 1e-3, az = fwidth(wz) + 1e-3;
    col = uA * 0.022 + uB * 0.02 * noise(vec2(x * 9.0, wz * 3.0));
    col += mix(uA, uC, 0.2) * 0.16 * exp(-abs(x) * 0.8) * exp(-z * 0.25);
    float dash = smoothstep(0.045 + aa, 0.045, abs(abs(x) - 0.62)) * smoothstep(0.30 + az, 0.30, abs(fract(wz * 0.35) - 0.5));
    float edge = smoothstep(0.05 + aa, 0.05, abs(abs(x) - 1.95));
    col += uC * (dash + 0.0) * 0.9 * fog + uA * edge * (0.8 + 1.2 * uKick) * fog;
    float side = step(2.1, abs(x));
    vec2 g = vec2(x, wz) * 0.9; vec2 gw = fwidth(g), ge = abs(fract(g) - 0.5);
    col += uB * side * max(smoothstep(0.5 - gw.x * 1.5, 0.5, ge.x), smoothstep(0.5 - gw.y * 1.5, 0.5, ge.y)) * 0.55 * fog;
  }
  // Lamps and traffic
  for (int i = 0; i < 9; i++) {
    float z = (float(i) + 1.0 - fract(z0 / 3.0)) * 3.0; if (z < 0.4) continue;
    float cx = bend * 0.020 * z * z * 0.5, near = exp(-z * 0.07);
    for (float sgn = -1.0; sgn < 2.0; sgn += 2.0) {
      vec2 base = vec2(cx + sgn * 2.35 / z, hz - 0.42 / z), top = base + vec2(0.0, 1.55 / z), tip = top + vec2(-sgn * 0.55 / z, 0.06 / z);
      float d = min(seg(p, base, top), seg(p, top, tip));
      col = mix(col, uA * 0.05, smoothstep(0.018 / z + px, 0.018 / z, d) * near);
      col += mix(uC, uA, 0.35) * exp(-length(p - tip) * z * 5.0) * (1.1 + 1.6 * uKick) * near;
    }
    float idc = floor(z0 / 3.0) + float(i), hc = hash(vec2(idc, 61.0));
    float zc = z * 0.8 + 1.2, lane = hc < 0.5 ? -1.28 : hc < 0.8 ? 1.28 : 9.0;
    vec3 lc = lane < 0.0 ? uC * 1.4 : uA * 1.5;
    vec2 c = vec2(bend * 0.020 * zc * zc * 0.5 + lane / zc, hz - 0.34 / zc);
    float g = exp(-length((p - c - vec2(0.16 / zc, 0.0)) * vec2(1.0, 1.6)) * zc * 10.0) + exp(-length((p - c + vec2(0.16 / zc, 0.0)) * vec2(1.0, 1.6)) * zc * 10.0);
    col += lc * g * near;
  }
  return uBg + col * 1.3;
}
