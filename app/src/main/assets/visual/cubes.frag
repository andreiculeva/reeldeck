// A block of cubes whose layers turn on the beat.
float ang0, prog; int ax; float lay;
vec3 turnLayer(vec3 p) {
  float a = ang0 * PI * 0.5 * prog; mat2 m = rot(a);
  if (ax == 0 && abs(p.x - lay) < 0.36) p.yz = m * p.yz; else if (ax == 1 && abs(p.y - lay) < 0.36) p.xz = m * p.xz; else if (ax == 2 && abs(p.z - lay) < 0.36) p.xy = m * p.xy;
  return p;
}
float gapc; vec3 cell;
float map(vec3 p) { float s = 0.72 + gapc; vec3 q = turnLayer(p * 0.72 / s); cell = clamp(floor(q / 0.72 + 0.5), -1.0, 1.0); vec3 f = q - cell * 0.72; return (box(f, vec3(0.30 - 0.05 * uKick)) - 0.035) * 0.72; }
vec3 scene(vec2 p) {
  float b = floor(uBeat), h = hash(vec2(b, floor(uSeed.x * 90.0))); ax = int(h * 3.0); lay = (floor(fract(h * 17.0) * 3.0) - 1.0) * 0.72; ang0 = fract(h * 41.0) < 0.5 ? 1.0 : -1.0; prog = smoothstep(0.0, 0.75, fract(uBeat)); gapc = 0.16 * uKick + 0.35 * uDrop;
  float yaw = uBeat * PI / 16.0 + uSeed.y * 6.0, pit = 0.55 + 0.25 * sin(uBeat * PI / 12.0), D = mix(3.9, 5.0, uSeed.z); vec3 ro = D * vec3(sin(yaw) * cos(pit), sin(pit), cos(yaw) * cos(pit)), f = -normalize(ro), r = normalize(cross(f, vec3(0, 1, 0))), u = cross(r, f), rd = normalize(p.x * r + p.y * u + 1.9 * f);
  float t = D - 2.3, d = 1.0; bool hit = false; for (int i = 0; i < 64; i++) { d = map(ro + rd * t); if (d < 0.0015) { hit = true; break; } t += d; if (t > D + 2.5) break; }
  vec3 col = mix(uB, uA, p.y * 0.3 + 0.4) * 0.06 + uA * exp(-length(p) * 1.7) * (0.06 + 0.35 * uKick);
  if (hit) {
    vec3 q = ro + rd * t; vec2 e = vec2(0.002, 0); vec3 n = normalize(vec3(map(q + e.xyy) - d, map(q + e.yxy) - d, map(q + e.yyx) - d)); map(q); float k = hash(ivec3(cell + 5.0) + int(uSeed.w * 90.0)); vec3 c = k < 0.42 ? uA : k < 0.68 ? uB : k < 0.84 ? uC * 0.8 : uA * 0.08;
    float l1 = max(0.0, dot(n, normalize(vec3(0.5, 0.9, 0.3)))), l2 = max(0.0, dot(n, normalize(vec3(-0.8, 0.1, 0.5)))), fr = pow(1.0 - max(0.0, dot(n, -rd)), 4.0); vec3 rr = reflect(rd, n);
    col = c * (0.06 + 0.70 * l1 + 0.22 * l2) + uC * smoothstep(0.80, 0.86, rr.y) * 0.30 + mix(uA, uB, 0.5) * fr * 0.6; col += c * pulse(fract(uBeat + k), 2.0) * 0.45 * uEnergy; float in_ = max(abs(q.x), max(abs(q.y), abs(q.z))); col += uA * smoothstep(0.75, 0.2, in_) * (0.6 + 2.0 * uKick);
  }
  return uBg + col * 1.25;
}
