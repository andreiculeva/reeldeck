// Broken glass. The shards tilt with the beat.
vec3 scene(vec2 p) {
  float n = mix(1.6, 4.0, uSeed.x);
  vec2 q = p * n + uSeed.yz * 40.0 + vec2(uTravel * 0.10, 0.0);
  vec2 ip = floor(q), fp = fract(q);
  float d1 = 9.0; vec2 mr = vec2(0.0), mc = vec2(0.0);
  for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
    vec2 g = vec2(x, y), c = ip + g;
    vec2 o = 0.5 + 0.42 * sin(uTravel * 0.25 + 6.2832 * vec2(hash(c), hash(c + 57.0)));
    vec2 r = g + o - fp; float d = dot(r, r);
    if (d < d1) { d1 = d; mr = r; mc = c; }
  }
  float edge = 9.0;
  for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
    vec2 g = vec2(x, y), c = ip + g;
    vec2 o = 0.5 + 0.42 * sin(uTravel * 0.25 + 6.2832 * vec2(hash(c), hash(c + 57.0)));
    vec2 r = g + o - fp;
    if (dot(r - mr, r - mr) > 1e-4) edge = min(edge, dot(0.5 * (mr + r), normalize(r - mr)));
  }
  float h = hash(mc + 11.0), k = hash(mc + 23.0);
  float hit = pulse(fract(uBeat + 0.5 * step(0.5, k)), 2.0) * uKick;
  vec2 tilt = (vec2(h, k) - 0.5) * (1.6 + 1.2 * hit);
  float refl = dot(tilt, -mr) * 1.3 + dot(p, tilt) * 0.5 + 0.5 * sin(uBeat * PI / 8.0 + h * 6.0);
  float band = smoothstep(0.25, 0.0, abs(fract(refl) - 0.5) - 0.12);
  vec3 base = h < 0.45 ? uA : h < 0.75 ? uB : h < 0.9 ? mix(uA, uC, 0.6) : uA * 0.15;
  vec3 col = base * (0.10 + 0.55 * band + 0.25 * k) * (0.75 + 1.1 * hit);
  col += uC * smoothstep(0.03, 0.0, abs(fract(refl) - 0.5)) * 0.35;
  float px = pix() * n;
  float line = smoothstep(0.018 + px, 0.018 - px, edge);
  col = mix(col, uBg, line * 0.9);
  col += uC * smoothstep(0.03 + px, 0.018, edge) * (1.0 - line) * 0.8;
  return uBg + col * 1.25;
}
