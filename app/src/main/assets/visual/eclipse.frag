// Totality.
vec3 scene(vec2 p) {
  vec2 c = (uSeed.xy - 0.5) * vec2(0.7, 0.35); p -= c;
  float R = mix(0.30, 0.62, uSeed.z) * (1.0 + 0.02 * uKick), r = length(p), px = pix();
  vec2 way = p / max(r, 1e-3); float t = uTravel * 0.10;
  float streak = 0.55 * noise(vec3(way * 3.2, t + r * 0.7)) + 0.45 * noise(vec3(way * 9.0, t * 1.7 - r * 1.2));
  float x = max(0.0, r - R) / R;
  float cor = exp(-x * mix(4.2, 1.4, streak * streak) / (0.7 + 0.8 * uBass)) * (0.35 + 1.1 * streak);
  vec3 col = mix(uB, uA, exp(-x * 1.3)) * cor * (0.75 + 1.0 * uKick) + uC * exp(-x * 11.0) * 0.9;
  vec2 g = p * 9.0 + 30.0, id = floor(g), f = fract(g) - 0.5 - (vec2(hash(id), hash(id + 9.0)) - 0.5) * 0.8;
  col += uC * exp(-dot(f, f) * 800.0) * step(0.75, hash(id + 3.0)) * (0.5 + uHat) * smoothstep(0.2, 1.2, x);
  float moon = smoothstep(R + px, R - px, r);
  float crater = fbm(p / R * 2.2 + 5.0);
  col = mix(col, mix(uA, uB, 0.4) * 0.025 * crater * (1.0 + 2.0 * smoothstep(0.7, 1.0, r / R)), moon);
  float a = uTravel * 0.12 + uSeed.w * 6.28; vec2 bead = R * vec2(cos(a), sin(a)); float bd = length(p - bead);
  col += uC * exp(-bd * 16.0) * (1.6 + 2.4 * uKick) + mix(uA, uC, 0.4) * exp(-abs(dot(p - bead, vec2(-sin(a), cos(a)))) * 60.0) * exp(-bd * 3.0) * 0.7;
  float prom = 0.0;
  for (int i = 0; i < 3; i++) { float pa = float(i) * 2.1 + uSeed.w * 9.0; vec2 q = rot(-pa) * p - vec2(R, 0.0); float l = abs(length(q * vec2(1.0, 0.8)) - 0.06 - 0.03 * uBass); prom += exp(-l * 70.0) * step(R, r); }
  return uBg + (col + uA * prom * 0.8) * 1.2;
}
