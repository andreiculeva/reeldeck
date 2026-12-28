// Instruments: radar, dials and a live trace.
vec3 radar(vec2 p, float h) {
  float r = length(p), a = atan(p.y, p.x), px = fwidth(r) + 1e-4;
  float in_ = step(r, 1.0);
  vec3 col = uA * 0.03 * in_;
  float rings = smoothstep(px * 1.5, 0.0, abs(fract(r * 4.0) - 0.5) / 4.0 - 0.0) ;
  col += uA * smoothstep(px * 1.6, 0.0, abs(r - floor(r * 4.0 + 0.5) / 4.0)) * step(r, 1.01) * 0.7;
  col += uA * smoothstep(px * 1.6, 0.0, min(abs(p.x), abs(p.y))) * in_ * 0.4;
  float sweep = fract((a / (2.0 * PI)) + uBeat * 0.125 + h);
  col += uB * pow(sweep, 7.0) * in_ * 0.9;
  for (int i = 0; i < 5; i++) {
    float hi = hash(vec2(float(i), h * 90.0)), ba = hi * 6.2832, br = 0.2 + 0.7 * hash(vec2(float(i), h * 40.0 + 5.0));
    vec2 b = br * vec2(cos(ba), sin(ba));
    float since = fract(ba / (2.0 * PI) + uBeat * 0.125 + h);
    col += uC * exp(-length(p - b) * 26.0) * pow(since, 3.0) * 2.4;
  }
  float tick = step(0.7, fract(a / (2.0 * PI) * 72.0)) * step(abs(r - 1.07), 0.03 + 0.03 * step(0.85, fract(a / (2.0 * PI) * 12.0 + 0.0)));
  return col + uC * tick * 0.6;
}
vec3 trace(vec2 p, float h) {
  vec2 e = abs(p);
  float px = fwidth(p.y) + 1e-4, box_ = step(max(e.x, e.y), 1.0);
  vec3 col = uB * 0.03 * box_;
  vec2 g = abs(fract(p * 4.0) - 0.5);
  col += uB * smoothstep(0.5 - px * 5.0, 0.5, max(g.x, g.y)) * 0.25 * box_;
  float amp = 0.18 + 0.55 * uBass;
  float x = p.x * 4.0;
  float y = amp * (sin(x * 2.0 + uTravel * 3.0) * 0.6 + 0.4 * sin(x * 5.0 - uTravel * 5.0 + h * 9.0) + 0.35 * uHigh * (noise(vec2(x * 14.0, uBeat * 6.0)) - 0.5));
  float slope = amp * (1.2 * cos(x * 2.0 + uTravel * 3.0) + 2.0 * cos(x * 5.0 - uTravel * 5.0 + h * 9.0)) * 4.0;
  float d = abs(p.y - y) / sqrt(1.0 + slope * slope);
  col += (mix(uA, uC, 0.5) * smoothstep(0.018 + px, 0.0, d) * 1.6 + uA * exp(-d * 14.0) * 0.5) * box_;
  col += uB * smoothstep(px * 2.0, 0.0, abs(max(e.x, e.y) - 1.0)) * 0.8;
  return col;
}
vec3 bars_(vec2 p, float h) {
  float n = 14.0, id = floor((p.x + 1.0) * 0.5 * n), f = fract((p.x + 1.0) * 0.5 * n);
  if (max(abs(p.x), abs(p.y)) > 1.0) return vec3(0.0);
  float band = id / n;
  float v = mix(mix(uBass, uMid, smoothstep(0.0, 0.5, band)), uHigh, smoothstep(0.5, 1.0, band));
  v *= 0.45 + 0.75 * noise(vec2(id * 3.0 + h * 30.0, uBeat * 2.0));
  float seg_ = floor((p.y + 1.0) * 0.5 * 16.0) / 16.0, sf = fract((p.y + 1.0) * 0.5 * 16.0);
  float on = step(seg_, v), cellM = step(0.12, f) * step(f, 0.88) * step(0.2, sf);
  vec3 c = seg_ > 0.75 ? uC : seg_ > 0.45 ? uB : uA;
  return c * cellM * mix(0.05, 1.05, on);
}
vec3 scene(vec2 p) {
  float n = uSeed.x < 0.35 ? 0.55 : uSeed.x < 0.75 ? 1.05 : 1.6;
  vec2 g = p * n * 0.5 + 0.5 * step(0.35, uSeed.x) + vec2(0.5);
  g.x += uTravel * 0.02;
  vec2 id = floor(g), q = (fract(g) - 0.5) * 2.0 * 1.16;
  float h = hash(id + floor(uSeed.y * 70.0));
  vec3 col = h < 0.36 ? radar(q, h) : h < 0.70 ? trace(q, h) : bars_(q, h);
  float px = pix() * n;
  vec2 c = abs(q) - 1.10;
  float corner = step(max(c.x, c.y), 0.0) * step(-0.14, min(c.x, c.y)) * step(-px * 2.5, max(c.x, c.y));
  col += uC * corner * 0.6;
  return uBg + col * 1.15;
}
