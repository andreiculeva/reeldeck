// A laser rig sweeping through haze.
vec3 scene(vec2 p) {
  vec2 full = uRes / min(uRes.x, uRes.y);
  float haze = 0.35 + 0.95 * fbm(p * 1.5 + vec2(uTravel * 0.14, uTravel * 0.05));
  vec3 col = mix(uB, uA, 0.4) * 0.05 * haze;
  int rigs = 2 + int(uSeed.x * 3.0);
  bool below = uSeed.y < 0.5;
  for (int k = 0; k < 4; k++) {
    if (k >= rigs) break;
    float fk = float(k), u = rigs == 1 ? 0.5 : fk / float(rigs - 1);
    vec2 o = vec2((u * 2.0 - 1.0) * full.x * 0.72, (below ? -1.0 : 1.0) * full.y * (0.92 + 0.06 * sin(fk * 2.0)));
    if (uSeed.z > 0.7) o = vec2((u * 2.0 - 1.0) * full.x * 0.5, 0.18 * sin(fk * 2.4));
    vec2 d = p - o;
    float a = atan(d.y, d.x), r = length(d);
    float n = 4.0 + floor(uSeed.w * 7.0);
    float fan = 0.28 + 0.62 * (0.5 + 0.5 * sin(stepBeat(2.0) * 2.1 + fk * 2.0));
    float mid = (uSeed.z > 0.7 ? 0.0 : below ? PI * 0.5 : -PI * 0.5) + 0.75 * sin(stepBeat(2.0) * 1.3 + fk * 1.7);
    float off = mod(a - mid + PI, 2.0 * PI) - PI;
    if (uSeed.z > 0.7) { fan = PI; n = n * 2.0; off = a + stepBeat(2.0) * 0.4 * (mod(fk, 2.0) * 2.0 - 1.0); }
    float x = off / fan * n * 0.5;
    float w = pix() / max(r, 0.05) * n / fan * 0.5;
    float line = abs(fract(x + 0.5) - 0.5);
    float inside = uSeed.z > 0.7 ? 1.0 : smoothstep(n * 0.5 + 0.35, n * 0.5 + 0.1, abs(x));
    float thin = smoothstep(0.012 / (r + 0.12) + w, 0.0, line), glow = exp(-line * r * 16.0 * fan / n * 2.0) * 0.22;
    float blink = 0.35 + 0.65 * step(0.3, hash(vec2(floor(x + 0.5) + fk * 9.0, floor(uBeat))));
    vec3 c = mod(fk, 2.0) < 1.0 ? uA : uB;
    // Smoke catches the beam unevenly along its length
    float dust = 0.45 + 0.9 * noise(vec2(r * 5.0 - uTravel * 0.6, x * 3.0 + fk * 7.0));
    col += (mix(c, uC, 0.55) * thin * 1.25 + c * glow) * inside * haze * dust * blink * (0.55 + 1.2 * uKick) * exp(-r * 0.22);
    col += mix(c, uC, 0.7) * exp(-r * 16.0) * (1.0 + 2.0 * uKick);
  }
  return uBg + col * 1.15;
}
