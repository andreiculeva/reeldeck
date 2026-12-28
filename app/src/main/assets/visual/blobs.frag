// Liquid metal balls that merge and split.
vec3 B[7];
float map(vec3 p) {
  float d = 9.0;
  for (int i = 0; i < 7; i++) d = smin(d, length(p - B[i]) - (0.30 + 0.05 * float(i % 3) + 0.05 * uKick), 0.42);
  return d;
}
vec3 env(vec3 r) {
  float up = r.y * 0.5 + 0.5;
  vec3 c = mix(uBg, uB * 0.55, pow(up, 2.0));
  c += uA * pow(max(0.0, 1.0 - abs(r.y + 0.12) * 2.6), 2.0) * 0.8;
  float bx = smoothstep(0.30, 0.24, abs(r.x - 0.35)) * smoothstep(0.35, 0.29, abs(r.y - 0.62));
  float by = smoothstep(0.10, 0.06, abs(r.x + 0.72));
  return c + mix(uA, uC, 0.7) * bx * (1.4 + 1.2 * uKick) + uB * by * 1.1 + uC * smoothstep(0.02, 0.0, abs(r.y - 0.25)) * 0.5;
}
vec3 scene(vec2 p) {
  float t = uTravel * 0.32 + uSeed.x * 40.0, spread = 0.72 + 0.35 * uBass + 0.35 * uDrop;
  for (int i = 0; i < 7; i++) { float f = float(i) * 1.7; B[i] = spread * vec3(sin(t * 0.9 + f * 1.3), sin(t * 1.1 + f * 2.1) * 0.75, cos(t * 0.7 + f)); }
  vec3 ro = vec3(0, 0, 3.4), rd = normalize(vec3(p * mix(0.75, 1.1, uSeed.y), -2.0));
  float s = 1.2, d = 1.0; bool hit = false;
  for (int i = 0; i < 48; i++) { d = map(ro + rd * s); if (d < 0.002) { hit = true; break; } s += d; if (s > 6.0) break; }
  vec3 col = env(rd) * 0.30 * exp(-dot(p, p) * 0.35);
  if (hit) {
    vec3 q = ro + rd * s; vec2 e = vec2(0.003, 0);
    vec3 n = normalize(vec3(map(q + e.xyy) - d, map(q + e.yxy) - d, map(q + e.yyx) - d));
    n = normalize(n + 0.03 * vec3(sin(q.yzx * 9.0 + t * 2.0)));
    float fr = 0.25 + 0.75 * pow(1.0 - max(0.0, dot(n, -rd)), 3.0);
    col = env(reflect(rd, n)) * fr * 2.0 + uA * 0.05 * (0.5 + 0.5 * n.y);
    if (uSeed.z > 0.6) col += mix(uA, uB, 0.5 + 0.5 * sin(dot(n, vec3(3.0, 5.0, 2.0)) + t)) * 0.30 * (0.4 + max(0.0, n.y));
  }
  return uBg + col;
}
