// Endless plumbing with something hot running through it.
float pid, along; vec2 way;
vec3 cellId = vec3(1e9), cellPipe[3]; float cellHash[3];
void look(vec3 id) {
  cellId = id;
  for (int a = 0; a < 3; a++) {
    vec3 k = a == 0 ? id : a == 1 ? id.yzx : id.zxy;
    float h = hash(vec2(k.y * 3.0 + float(a) * 40.0, k.z)); cellHash[a] = h;
    if (h >= 0.50) cellPipe[a] = vec3((vec2(hash(vec2(k.z, k.y + 7.0)), h) - 0.5) * 0.42, 0.08 + 0.07 * hash(vec2(k.y, k.z + 21.0)));
  }
}
float map(vec3 p) {
  vec3 id = floor(p), q = p - id - 0.5; float d = 9.0; pid = 0.0; along = 0.0;
  if (id != cellId) look(id);     // the same for every step inside one cell
  for (int a = 0; a < 3; a++) {
    float h = cellHash[a]; if (h < 0.50) continue;
    vec3 r = a == 0 ? q.xyz : a == 1 ? q.yzx : q.zxy;
    float R = cellPipe[a].z, l = length(r.yz - cellPipe[a].xy), e = min(l - R, max(l - R - 0.035, abs(r.x) - 0.05));
    if (e < d) { d = e; pid = h * 9.0 + float(a); along = r.x + (a == 0 ? id.x : a == 1 ? id.y : id.z); }
  }
  return max(min(d, 0.5), 0.36 - length(p.xy - way));
}
vec3 scene(vec2 p) {
  vec3 ro = vec3(0.5, 0.5, 0.0) + vec3(uSeed.x * 40.0, floor(uSeed.y * 40.0), uTravel * 0.42); ro.xy += 0.25 * vec2(sin(uBeat * PI / 16.0), cos(uBeat * PI / 13.0)); way = ro.xy; vec3 rd = normalize(vec3(rot((uSeed.z - 0.5) * 2.0) * p, 1.15)); rd.xz = rot(0.45 * sin(uBeat * PI / 24.0) + uSeed.w - 0.5) * rd.xz; float t = 0.12, d = 1.0; bool hit = false;
  for (int i = 0; i < 80; i++) { d = map(ro + rd * t); if (d < 0.0015 * (1.0 + t)) { hit = true; break; } t += d * 0.8; if (t > 10.0) break; } vec3 col = uA * 0.02;
  if (hit) { vec3 q = ro + rd * t; float h = pid, al = along; vec2 e = vec2(0.002, 0); vec3 n = normalize(vec3(map(q + e.xyy) - d, map(q + e.yxy) - d, map(q + e.yyx) - d)); float k = fract(h * 3.7), dif = max(0.0, dot(n, normalize(vec3(-0.5, 0.8, -0.4)))), sp = pow(max(0.0, dot(reflect(rd, n), normalize(vec3(-0.5, 0.8, -0.4)))), 30.0), fr = pow(1.0 - max(0.0, dot(n, -rd)), 3.0); vec3 c = k < 0.5 ? uA : k < 0.8 ? uB : mix(uC, uA, 0.4); float run = pulse(fract(uBeat * 0.5 - al * 0.25 + k * 3.0), 2.2); col = c * (0.05 + 0.65 * dif + 0.15 * max(0.0, dot(n, -rd))) + uC * sp * 0.8 + mix(uB, uA, k) * fr * 0.35; if (k > 0.35) col += mix(c, uC, 0.35) * run * 1.4 * (0.4 + uEnergy); }
  return uBg + mix(uA * 0.05 + uB * 0.03, col * 1.15, exp(-t * 0.24));
}
