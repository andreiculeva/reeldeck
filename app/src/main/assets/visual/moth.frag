// Moths with eyes on their wings.
vec4 moth(vec2 p, float h, float px) {
  float flap = cos(uBeat * PI + h * 6.0), op = 0.62 + 0.38 * flap; vec2 q = vec2(abs(p.x) / max(op, 0.2), p.y); float r, a; vec3 col = vec3(0.0); float al = 0.0;
  vec3 c0 = h < 0.6 ? uA : uB, c1 = h < 0.6 ? uB : uA;
  for (int w = 0; w < 2; w++) {
    vec2 o = w == 0 ? vec2(0.05, -0.05) : vec2(0.04, 0.12); vec2 d = q - o; r = length(d); a = atan(d.y, d.x);
    float R = w == 0 ? 0.62 * pow(max(0.0, cos((a + 0.62) * 1.05)), 0.5) * (1.0 + 0.05 * sin(a * 16.0)) : 0.95 * pow(max(0.0, cos((a - 0.52) * 1.25)), 0.55) * (1.0 + 0.10 * exp(-pow((a - 0.75) * 4.0, 2.0)) + 0.02 * sin(a * 22.0));
    float dd = r - R, m = smoothstep(px, -px, dd) * step(0.02, R); if (m <= 0.0) continue;
    float k = r / max(R, 0.01), vein = smoothstep(0.03, 0.0, abs(fract(a * 3.4 + h) - 0.5) * k) * 0.5, band = smoothstep(0.08, 0.0, abs(k - 0.80 - 0.03 * sin(a * 20.0)) - 0.03), dust = noise(d * 38.0) * 0.4 + 0.75;
    vec3 c = mix(c0 * 0.22, c0 * 0.85, smoothstep(0.05, 0.75, k)) * dust; c = mix(c, uC * 0.75, band); c = mix(c, uBg, smoothstep(0.90, 0.98, k) * 0.8 + vein * 0.6);
    vec2 e = q - (w == 0 ? vec2(0.33, -0.30) : vec2(0.52, 0.42)); float er = length(e) / (w == 0 ? 0.105 : 0.155);
    if (er < 1.0) { c = er < 0.42 + 0.12 * uBass ? uBg : er < 0.72 ? c1 * (1.0 + 1.3 * uKick) : er < 0.86 ? uBg : uC * 0.9; if (length(e / (w == 0 ? 0.105 : 0.155) - vec2(-0.16, 0.18)) < 0.12) c = uC; }
    col = mix(col, c * (0.55 + 0.55 * op), m); al = max(al, m);
  }
  float b = seg(vec2(abs(p.x), p.y), vec2(0.0, 0.22), vec2(0.0, -0.36)) - 0.055 - 0.018 * sin(p.y * 30.0 + 1.0) * step(p.y, 0.1); float bm = smoothstep(px, -px, b); col = mix(col, mix(c0, uC, 0.35) * (0.25 + 0.35 * smoothstep(0.06, 0.0, abs(p.x))), bm); al = max(al, bm);
  float an = abs(length(vec2(abs(p.x) - 0.24, p.y - 0.26)) - 0.24); float am = smoothstep(0.014 + px, 0.010, an) * step(abs(p.x), 0.20) * step(0.26, p.y); col = mix(col, mix(c0, uC, 0.5) * 0.7, am); return vec4(col, max(al, am));
}
vec3 scene(vec2 p) {
  float px = pix(); vec3 bg = mix(uB, uA, 0.4) * (0.03 + 0.10 * exp(-dot(p, p) * 0.7) * (1.0 + 2.0 * uKick));
  if (uSeed.x < 0.45) { p.y += 0.05 * sin(uBeat * PI); vec4 m = moth(rot(0.10 * sin(uBeat * PI * 0.25) + (uSeed.y - 0.5) * 0.7) * p / mix(0.95, 1.4, uSeed.z), uSeed.w, px); return uBg + mix(bg, m.rgb, m.a) * 1.3; }
  vec3 col = bg;
  for (int k = 0; k < 3; k++) { float s = 0.9 + 0.55 * float(2 - k); vec2 g = p * s * 0.75 + vec2(float(k) * 0.37, uTravel * 0.05 * float(k + 1)) + uSeed.yz * 20.0, id = floor(g); float h = hash(id + float(k) * 17.0); if (h < 0.35) continue; vec2 q = (fract(g) - 0.5) * 2.0; q.y += 0.12 * sin(uBeat * PI + h * 6.0); vec4 m = moth(rot((h - 0.6) * 2.4) * q * 1.18, fract(h * 13.0), px * s * 1.8); col = mix(col, m.rgb * (0.4 + 0.3 * float(k)), m.a); }
  return uBg + col * 1.3;
}
