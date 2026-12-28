// Coloured smoke folding into itself, lit from inside.
vec3 scene(vec2 p) {
  float t = uTravel * 0.16;
  vec2 q = p * mix(0.7, 1.3, uSeed.x) + uSeed.yz * 20.0;
  vec2 a = vec2(fbm(q + vec2(0.0, -t)), fbm(q + vec2(5.2, 1.3 - t * 0.7)));
  vec2 b = vec2(fbm(q + 3.2 * a + vec2(1.7 - t, 9.2)), fbm(q + 3.2 * a + vec2(8.3, 2.8 + t * 0.6)));
  float f = fbm(q + 3.0 * b);
  vec2 g = vec2(dFdx(f), dFdy(f)) / pix();
  g /= 1.0 + 0.25 * length(g);
  float light = clamp(0.55 + dot(g, vec2(-0.16, 0.28)), 0.0, 1.5);
  float dens = smoothstep(0.25, 0.85, f);
  vec3 col = mix(uB, uA, smoothstep(0.30, 0.70, b.x)) * dens * light * 1.15;
  col += uC * pow(smoothstep(0.55, 0.95, f * a.y * 1.9), 2.0) * light * (0.5 + 0.8 * uMid);
  float core = exp(-length(p - 0.4 * (uSeed.zw - 0.5)) * 2.2);
  col += mix(uA, uC, 0.4) * core * dens * (0.25 + 1.7 * uKick);
  return uBg + col;
}
