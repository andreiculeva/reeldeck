// Circuit traces with pulses running along them.
vec3 layer(vec2 p, float n, float seed, vec3 c0, vec3 c1) {
  vec2 g = p * n; vec2 id = floor(g), q = fract(g) - 0.5;
  float h = hash(id + seed), px = pix() * n;
  float chk = mod(id.x + id.y, 2.0) * 2.0 - 1.0;
  float d, along;
  if (h < 0.80) {
    if (hash(id + seed + 9.0) < 0.5) q.x = -q.x;
    vec2 c = dot(q, vec2(1.0)) > 0.0 ? vec2(0.5) : vec2(-0.5);
    // Chamfered corners, as on a real board
    vec2 r = abs(q - c);
    float oct = max(max(r.x, r.y), (r.x + r.y) * 0.7071 + 0.06);
    d = abs(oct - 0.5); along = atan(r.y, r.x) / (PI * 0.5) * (c.x > 0.0 ? 1.0 : -1.0);
  } else { d = min(abs(q.x), abs(q.y)); along = abs(q.x) < abs(q.y) ? q.y : q.x; }
  float wire = smoothstep(0.075 + px, 0.075 - px, d);
  float run = fract(along * 0.5 * chk + hash(id * 0.31 + seed) - uBeat * 0.5);
  float puls = exp(-run * 7.0) * step(0.45, hash(id + 31.0 + floor(uBeat * 0.5)));
  vec3 col = c0 * wire * (0.20 + 0.10 * uBass) + mix(c0, uC, 0.6) * smoothstep(0.045 + px, 0.0, d) * puls * 2.6;
  col += c0 * exp(-d * 9.0) * puls * 0.45;
  if (h > 0.80) {
    float r = length(q), pad = 0.24;
    col = mix(col, c1 * (0.45 + 1.5 * pulse(fract(uBeat + h * 7.0), 2.0)), smoothstep(pad + px, pad - px, r));
    col = mix(col, uBg, smoothstep(0.11 + px, 0.11 - px, r));
  }
  return col;
}
vec3 scene(vec2 p) {
  p = rot(floor(uSeed.x * 4.0) * PI * 0.25) * p + uTravel * vec2(0.03, 0.05);
  float n = mix(2.2, 4.5, uSeed.y);
  vec3 col = layer(p + 3.0, n * 2.0, 40.0, uB * 0.35, uB * 0.4);
  col = col * 0.55 + layer(p, n, floor(uSeed.z * 90.0), uA, uB);
  return uBg + uA * 0.012 + col;
}
