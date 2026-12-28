// Light speed.
vec3 scene(vec2 p) {
  p += 0.18 * vec2(sin(uBeat * PI / 8.0), cos(uBeat * PI / 11.0));
  p = rot(uTravel * 0.04 * sign(uSeed.x - 0.5)) * p;
  float r = length(p) + 1e-4, a = atan(p.y, p.x) / (2.0 * PI) + 0.5;
  vec3 col = vec3(0.0);
  for (int k = 0; k < 4; k++) {
    float fk = float(k), n = floor(mix(60.0, 190.0, fk / 3.0) * mix(0.6, 1.2, uSeed.y));
    float id = floor(a * n), f = (fract(a * n) - 0.5) / n * 2.0 * PI * r;
    float h = hash(vec2(id, fk + 3.0)), h2 = hash(vec2(id, fk + 17.0));
    if (h < 0.30) continue;
    float z = fract(h2 + uTravel * (0.10 + 0.10 * h) * (1.0 + 0.2 * fk));
    float pos = 0.04 + 2.2 * z * z * z;
    float len = 0.03 + pos * (0.22 + 0.55 * uKick + 0.4 * uBuild + 0.5 * uDrop);
    float x = (pos - r) / len;                        // 0 at the head, 1 at the tail
    float w = 0.0016 + 0.0050 * pos;
    float s = smoothstep(w + pix(), 0.0, abs(f)) * step(0.0, x) * smoothstep(1.0, 0.0, x);
    vec3 c = h < 0.62 ? uA : h < 0.85 ? uB : uC;
    col += mix(c, uC, 0.75 * exp(-max(x, 0.0) * 5.0)) * s * (0.6 + 1.6 * z);
  }
  col += mix(uA, uC, 0.5) * exp(-r * 8.0) * (0.35 + 1.4 * uKick);
  col += uB * exp(-r * 1.6) * 0.10;
  return uBg + col * 1.2;
}
