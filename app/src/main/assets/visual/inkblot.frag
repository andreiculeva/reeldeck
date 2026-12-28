// Symmetrical ink blots that keep changing their mind.
vec3 scene(vec2 p) {
  if (uSeed.x > 0.75) p = p.yx;
  vec2 q = vec2(abs(p.x), p.y); float t = uTravel * 0.12 + uSeed.y * 60.0;
  vec2 w = q + 0.35 * vec2(fbm(q * 1.7 + vec2(0.0, t)), fbm(q * 1.7 + vec2(4.0, -t))) - 0.17;
  float body = fbm(w * mix(2.2, 4.2, uSeed.z) + vec2(t * 0.25, t * 0.4));
  float reach = 1.05 + 0.25 * uBass, fall = smoothstep(reach, 0.15, length(q * vec2(0.85, 1.0)));
  float v = body * 1.05 + fall * 0.34 - 0.66 + 0.05 * uKick;
  float px = fwidth(v) + 1e-4, ink = smoothstep(-px, px, v), wet = smoothstep(0.0, 0.10, v);
  float v2 = fbm(w * 3.4 + 9.0 - t * 0.3) + fall * 0.35 - 0.78; float spot = smoothstep(-fwidth(v2), fwidth(v2), v2) * (1.0 - ink);
  bool light = uSeed.w < 0.55;
  vec3 paper = light ? mix(uC, uA, 0.06) * (0.72 + 0.06 * noise(p * 60.0)) : uBg + uA * 0.02;
  vec3 dark = light ? uBg + uA * 0.03 : mix(uA, uC, 0.10);
  vec3 col = mix(paper, uB * (light ? 0.75 : 0.6), spot);
  vec3 body_ = light ? mix(uA * 0.7, dark, wet) : mix(uB, uA, wet) * (0.5 + 0.7 * wet + 0.6 * uKick);
  col = mix(col, body_, ink);
  float halo = smoothstep(-0.09, 0.0, v) * (1.0 - ink);
  return mix(col, light ? uA * 0.55 : uA * 0.4, halo * 0.35);
}
