// A polished knot, turning.
float P, Q;
float map(vec3 p, out float along) {
  float a = atan(p.y, p.x), r = length(p.xy); float d = 9.0; along = 0.0; int n = int(P);
  for (int i = 0; i < 5; i++) { if (i >= n) break; float th = (a + 2.0 * PI * float(i)) * Q / P; vec2 c = vec2(1.0 + 0.40 * cos(th), 0.40 * sin(th)); float k = length(vec2(r, p.z) - c) - (0.165 + 0.03 * uBass + 0.05 * pulse(fract(uBeat * 0.5 - (a + 2.0 * PI * float(i)) / (2.0 * PI * P)), 2.5)); if (k < d) { d = k; along = (a + 2.0 * PI * float(i)) / (2.0 * PI * P); } } return d * 0.60;
}
vec3 scene(vec2 p) {
  P = uSeed.x < 0.4 ? 2.0 : uSeed.x < 0.7 ? 3.0 : 2.01; Q = P == 2.0 ? 3.0 : P == 3.0 ? 5.0 : 5.0; P = floor(P); vec3 ro = vec3(0, 0, mix(3.6, 4.6, uSeed.y)), rd = normalize(vec3(p, -1.9)); mat2 A = rot(uBeat * PI / 16.0 + uSeed.z * 6.0), B = rot(0.7 * sin(uBeat * PI / 20.0) + 0.5); ro.yz = B * ro.yz; rd.yz = B * rd.yz; ro.xz = A * ro.xz; rd.xz = A * rd.xz;
  float t = 1.6, d = 1.0, u, uu; bool hit = false; for (int i = 0; i < 80; i++) { d = map(ro + rd * t, u); if (d < 0.0015) { hit = true; break; } t += d; if (t > 7.0) break; }
  vec3 col = uB * 0.05 * (1.3 + p.y) + uA * exp(-length(p) * 1.8) * (0.05 + 0.30 * uKick);
  if (hit) { vec3 q = ro + rd * t; vec2 e = vec2(0.002, 0); vec3 n = normalize(vec3(map(q + e.xyy, uu) - d, map(q + e.yxy, uu) - d, map(q + e.yyx, uu) - d)); vec3 r = reflect(rd, n); r.xz = r.xz * A; r.yz = r.yz * B; vec3 nv = n; nv.xz = nv.xz * A; nv.yz = nv.yz * B;
    float dif = max(0.0, dot(nv, normalize(vec3(-0.5, 0.8, 0.5)))), fr = 0.10 + 0.90 * pow(1.0 - max(0.0, dot(n, -rd)), 3.0), sb = smoothstep(0.12, 0.05, abs(r.y - 0.55)) + 0.6 * smoothstep(0.08, 0.03, abs(r.x + 0.6)); float stripe = uSeed.w < 0.5 ? smoothstep(-0.15, 0.15, sin(u * 2.0 * PI * 24.0)) : 1.0; vec3 c = mix(uB, uA, stripe); float run = pulse(fract(uBeat * 0.5 - u), 3.0);
    col = c * (0.05 + 0.60 * dif) + uC * sb * 0.75 + mix(uA, uB, 0.5 + 0.5 * r.x) * fr * 0.55 + mix(c, uC, 0.4) * run * 1.1; }
  return uBg + col * 0.85;
}
