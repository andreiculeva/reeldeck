// Clocks that all disagree, and tick together.
vec3 face(vec2 p, float h, float px) {
  float r = length(p), a = atan(p.x, p.y) / (2.0 * PI); vec3 c = h < 0.5 ? uA : h < 0.8 ? uB : uC; bool light = hash(vec2(h * 99.0, 2.0)) < 0.45; vec3 dial = light ? mix(uC, c, 0.12) * 0.72 : uBg + c * 0.05, ink = light ? uBg + c * 0.03 : mix(c, uC, 0.35);
  vec3 col = dial * (0.85 + 0.25 * p.y); float m60 = abs(fract(a * 60.0) - 0.5), m12 = abs(fract(a * 12.0) - 0.5); m60 = 0.5 - m60; m12 = 0.5 - m12; col = mix(col, ink, smoothstep(0.10, 0.06, m60) * step(0.86, r) * step(r, 0.92)); col = mix(col, ink, smoothstep(0.055, 0.04, m12) * step(0.74, r) * step(r, 0.92));
  float tick = stepBeat(1.0) + floor(h * 60.0), dir = h < 0.85 ? 1.0 : -1.0; float hs = tick / 16.0 * dir, hm = tick / 64.0 * dir * 3.0 + h * 3.0, hh = tick / 256.0 * dir * 3.0 + h * 7.0;
  vec2 dm = vec2(sin(hm * 2.0 * PI), cos(hm * 2.0 * PI)), dh = vec2(sin(hh * 2.0 * PI), cos(hh * 2.0 * PI)), ds = vec2(sin(hs * 2.0 * PI), cos(hs * 2.0 * PI)); vec2 s = p + vec2(-0.03, 0.05); col *= 1.0 - 0.35 * smoothstep(0.05, 0.0, min(seg(s, vec2(0.0), dm * 0.74), seg(s, vec2(0.0), dh * 0.48)) - 0.02);
  col = mix(col, ink, smoothstep(px, -px, seg(p, -dh * 0.12, dh * 0.48) - 0.040)); col = mix(col, ink, smoothstep(px, -px, seg(p, -dm * 0.12, dm * 0.74) - 0.026)); vec3 sc = light ? uA : uB; col = mix(col, sc * 1.1, smoothstep(px, -px, seg(p, -ds * 0.20, ds * 0.80) - 0.011)); col = mix(col, sc, smoothstep(px, -px, r - 0.055));
  float rim = abs(r - 0.985) - 0.035; vec3 metal = mix(c, uC, 0.3) * (0.18 + 0.75 * pow(0.5 + 0.5 * sin(a * 2.0 * PI * 2.0 + 0.8), 3.0)); col = mix(col, metal, smoothstep(px, -px, rim)); return mix(vec3(-1.0), col * (0.85 + 0.45 * uKick), smoothstep(px, -px, r - 1.02));
}
vec3 scene(vec2 p) {
  vec3 col = mix(uB, uA, 0.5) * 0.04; float px = pix(); if (uSeed.x < 0.3) { vec3 f = face((p - (uSeed.yz - 0.5) * 0.3) / mix(0.85, 1.5, uSeed.w), uSeed.y, px); return uBg + (f.x < 0.0 ? col + uA * 0.25 * exp(-max(0.0, length(p) - 0.9) * 3.0) * uKick : f) * 1.4; }
  p = rot((uSeed.y - 0.5) * 0.8) * p; for (int k = 0; k < 2; k++) { float n = k == 0 ? 1.5 : 0.85; vec2 g = p * n + uSeed.zw * 20.0 + vec2(float(k) * 0.5, uTravel * 0.04 * float(k + 1)); g.x += 0.5 * mod(floor(g.y), 2.0); vec2 id = floor(g); float h = hash(id + float(k) * 9.0); if (k == 1 && h < 0.35) continue; float R = 0.60 + 0.30 * hash(id + 4.0); vec2 q = (fract(g) - 0.5) * 2.0 / R; if (k == 1) col *= 1.0 - 0.6 * smoothstep(1.35, 0.95, length(q + vec2(-0.08, 0.10))); vec3 f = face(q, fract(h * 7.0), px * n * 2.0 / R); if (f.x >= 0.0) col = f * (k == 0 ? 0.35 : 1.0); }
  return uBg + col * 1.4;
}
