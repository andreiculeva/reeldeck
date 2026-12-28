// A wall of loudspeakers. The cones pump with the bass.
vec3 scene(vec2 p) {
  float n = 0.62 + floor(uSeed.x * 3.0) * 0.42;
  p = rot((uSeed.y - 0.5) * 0.7) * p;
  vec2 g = p * n + vec2(uSeed.z, uSeed.w + uTravel * 0.05);
  vec2 id = floor(g), q = (fract(g) - 0.5) * 2.0;
  float px = pix() * n * 2.0;
  float h = hash(id + 3.0);
  bool twin = h > 0.62;
  if (twin) { q *= 2.0; px *= 2.0; vec2 s = floor(q * 0.5 + 0.5); q = fract(q * 0.5 + 0.5) * 2.0 - 1.0; id += s * 0.37; }
  float push = uBass * 0.6 + uKick * (0.7 + 0.6 * hash(id * 7.0));
  float r = length(q), a = atan(q.y, q.x);
  vec2 L = normalize(vec2(-0.6, 0.8));
  float lit = dot(q / max(r, 1e-3), L);
  vec3 col = uA * 0.035 * (0.7 + 0.5 * noise(q * 30.0));                      // cabinet
  float cab = max(abs(q.x), abs(q.y));
  col += uA * 0.25 * smoothstep(px * 2.0, 0.0, abs(cab - 0.965));
  float screw = length(abs(q) - 0.84);
  col = mix(col, uC * 0.25 * (0.6 + 0.6 * step(abs(dot(abs(q) - 0.84, vec2(0.7, 0.7))), 0.012)), smoothstep(0.05 + px, 0.05, screw));
  float R = 0.84;
  float rim = smoothstep(R + px, R, r);
  vec3 ring = mix(uB, uC, 0.3) * (0.10 + 0.30 * max(0.0, lit)) * (0.7 + 0.6 * step(0.0, sin(a * 8.0 + 0.4)));
  col = mix(col, ring, rim);
  float sur = (r - 0.66) / 0.10;                                               // rubber surround
  vec3 rubber = uA * (0.03 + 0.20 * max(0.0, -sur * lit) + 0.12 * exp(-sur * sur * 6.0));
  col = mix(col, rubber, smoothstep(0.76 + px, 0.76, r));
  float cr = 0.56 + 0.02 * push;                                               // cone
  float depth = 1.0 - r / cr;
  vec3 cone = mix(uA, uB, 0.15) * (0.05 + 0.55 * pow(max(0.0, -lit), 1.5) + 0.35 * pow(max(0.0, cos(a * 2.0 + 0.9)), 10.0)) * (0.45 + 0.9 * r / cr);
  cone *= 0.85 + 0.15 * sin(r * 90.0 - push * 6.0);
  cone *= 0.8 + 0.9 * push;
  col = mix(col, cone, smoothstep(cr + px, cr - px, r));
  float cap = 0.20 + 0.045 * push;
  vec3 dome = mix(uA, uC, 0.5) * (0.10 + 0.9 * pow(max(0.0, dot(normalize(vec3(q / cap, 0.8)), normalize(vec3(L, 0.9)))), 5.0)) * (0.7 + 0.9 * push);
  col = mix(col, dome, smoothstep(cap + px, cap - px, r));
  float wave = exp(-pow((r - 0.2 - fract(uBeat) * 1.1) * 7.0, 2.0)) * pulse(fract(uBeat), 2.0);
  col += uA * wave * 0.5 * uKick;
  return uBg + col * 1.7;
}
