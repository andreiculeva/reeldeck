// A Julia set whose shape wanders with the music.
vec3 scene(vec2 p) {
  float t = uTravel * 0.045 + uSeed.x * 6.2832;
  vec2 c = uSeed.y < 0.5 ? 0.7885 * vec2(cos(t), sin(t)) : vec2(-0.76 + 0.05 * cos(t), 0.12 + 0.07 * sin(t * 1.3));
  c *= 1.0 + 0.012 * uBass;
  vec2 z = rot(uTravel * 0.03) * p * mix(0.62, 1.05, uSeed.z);
  float n = 0.0, trap = 9.0, m = 0.0;
  for (int i = 0; i < 64; i++) {
    z = vec2(z.x * z.x - z.y * z.y, 2.0 * z.x * z.y) + c;
    m = dot(z, z); trap = min(trap, abs(z.x * z.y) + 0.12 * abs(z.x));
    if (m > 64.0) break;
    n += 1.0;
  }
  vec3 col;
  if (m > 64.0) {
    float s = n - log2(log2(m) * 0.5) + 1.0;
    float k = sqrt(max(s, 0.0) / 64.0);
    float band = 0.5 + 0.5 * cos(6.2832 * (s * 0.11 - uTravel * 0.10));
    col = ramp(0.12 + pow(k, 0.7) * 0.95) * (0.35 + 0.85 * band);
    col += mix(uB, uC, 0.4) * exp(-trap * 9.0) * 0.8;
    col += uC * exp(-abs(fract(k * 3.2 - uBeat * 0.25) - 0.5) * 14.0) * 0.35 * uKick;
  } else col = mix(uBg, uA, 0.10) + uB * exp(-trap * 14.0) * (0.6 + 1.4 * uKick);
  return uBg + col;
}
