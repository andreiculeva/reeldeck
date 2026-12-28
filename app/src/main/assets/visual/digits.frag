// A wall of changing characters in many sizes.
int row_(int g, int row) {
  const int F[98] = int[98](
    14,17,19,21,25,17,14, 4,12,4,4,4,4,14, 14,17,1,2,4,8,31, 31,2,4,2,1,17,14, 2,6,10,18,31,2,2,
    31,16,30,1,1,17,14, 6,8,16,30,17,17,14, 31,1,2,4,8,8,8, 14,17,17,14,17,17,14, 14,17,17,15,1,2,12,
    4,4,31,4,4,0,0, 17,10,4,10,17,0,0, 31,17,17,17,17,17,31, 1,2,2,4,8,8,16);
  return F[g * 7 + row];
}
float glyph(vec2 q, float pick, float px) {
  // q spans 0..1 in the cell
  vec2 g = (q - vec2(0.12, 0.08)) / vec2(0.76, 0.84) * vec2(5.0, 7.0);
  if (g.x < 0.0 || g.y < 0.0 || g.x >= 5.0 || g.y >= 7.0) return 0.0;
  ivec2 c = ivec2(g);
  float on = float((row_(int(pick * 13.99), 6 - c.y) >> (4 - c.x)) & 1);
  vec2 f = abs(fract(g) - 0.5);
  return on * smoothstep(0.46 + px, 0.46 - px, max(f.x, f.y));
}
vec3 scene(vec2 p) {
  p = rot(floor(uSeed.x * 3.0 - 1.0) * 0.16) * p;
  vec2 g = p * mix(0.8, 1.6, uSeed.y) + vec2(0.0, uTravel * 0.06) + uSeed.zw * 9.0;
  float n = 1.0;
  vec2 id = floor(g);
  for (int i = 0; i < 4; i++) { if (hash(id + float(i) * 13.0) < 0.42) break; n *= 2.0; id = floor(g * n) + float(i) * 31.0; }
  vec2 q = fract(g * n);
  float h = hash(id + 3.0), speed = h < 0.4 ? 1.0 : h < 0.7 ? 2.0 : 0.5;
  float b = uBeat * speed + h * 3.0, f = fract(b);
  float px = pix() * n * 7.0;
  // The old character slides out as the new one slides in
  float s = smoothstep(0.0, 0.35, f);
  float a0 = glyph(q + vec2(0.0, s), hash(vec2(floor(b) - 1.0, h * 99.0)), px), a1 = glyph(q + vec2(0.0, s - 1.0), hash(vec2(floor(b), h * 99.0)), px);
  float on = max(a0, a1);
  float hot = exp(-f * 2.5) * step(0.35, hash(id + 71.0));
  vec3 c = h < 0.5 ? uA : h < 0.8 ? uB : uC;
  bool solid = hash(id + 19.0) < 0.22;
  vec3 fg = c * (0.35 + 0.35 * uEnergy + 1.1 * hot), bg_ = uBg + c * 0.03;
  if (solid) { vec3 t = fg; fg = uBg * 1.5; bg_ = t * 0.75; }
  vec2 e = abs(q - 0.5);
  float frame = smoothstep(0.49, 0.49 - pix() * n, max(e.x, e.y));
  return mix(bg_, fg, on) * mix(0.25, 1.0, frame) + uBg;
}
