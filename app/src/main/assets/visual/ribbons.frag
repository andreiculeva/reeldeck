// Silk ribbons, hundreds of fine threads.
vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 2.2) * p;
  float t = uTravel * 0.30, px = pix();
  vec3 col = vec3(0.0);
  for (int b = 0; b < 3; b++) {
    float fb = float(b), sd = uSeed.y * 20.0 + fb * 7.3;
    const int N = 16;
    // Neighbouring threads differ by the same small turn, so each wave is worked out once and then turned
    float x = p.x * 1.2, m = 1.0 / float(N - 1);
    float base = 0.55 * sin(x * 0.9 + t + sd), slope = 0.495 * cos(x * 0.9 + t + sd), a1 = x * 2.1 - t * 1.3 + sd, a2 = x * 1.3 + t * 0.7 + sd * 2.0;
    vec2 w1 = vec2(cos(a1), sin(a1)), w2 = vec2(cos(a2), sin(a2)), s1 = vec2(cos(1.9 * m), sin(1.9 * m)), s2 = vec2(cos(0.6 * m), sin(0.6 * m));
    float run = 1.0 * pulse(fract(uBeat - x * 0.18 + fb * 0.33), 2.0) * uEnergy, wide = 0.55 + 0.55 * uBass;
    for (int i = 0; i < N; i++) {
      float u = float(i) * m;
      float y = base + 0.28 * w1.y + (u - 0.5) * wide * w2.y;
      float dy = 1.2 * (slope + 0.588 * w1.x);
      float d = abs(p.y - y) / sqrt(1.0 + dy * dy);
      float w = 0.0022 + 0.0035 * u * uKick;
      float l = smoothstep(w + px * 1.2, 0.0, d) + 0.10 * exp(-d * 45.0);
      vec3 c = b == 0 ? mix(uA, uB, u) : b == 1 ? mix(uB, uC, u * 0.7) : mix(uA, uC, u * 0.6);
      col += c * l * (0.30 + 0.35 * u + run);
      w1 = vec2(w1.x * s1.x - w1.y * s1.y, w1.x * s1.y + w1.y * s1.x);
      w2 = vec2(w2.x * s2.x - w2.y * s2.y, w2.x * s2.y + w2.y * s2.x);
    }
  }
  return uBg + col;
}
