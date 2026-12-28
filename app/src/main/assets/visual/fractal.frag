// Flying through a structure that repeats at every scale.
float map(vec3 p, out float trap) {
  p = abs(mod(p + 1.5, 3.0) - 1.5);
  float s = 1.0, d = 0.0; trap = 9.0;
  if (uSeed.x < 0.5) {
    d = box(p, vec3(1.0)) * 0.0 - 1.0;
    d = -9.0;
    vec3 q = p; float sc = 1.0;
    for (int i = 0; i < 4; i++) {
      vec3 a = mod(q * sc, 2.0) - 1.0; sc *= 3.0;
      vec3 r = abs(1.0 - 3.0 * abs(a));
      float da = max(r.x, r.y), db = max(r.y, r.z), dc = max(r.z, r.x);
      float c = (min(da, min(db, dc)) - 1.0) / sc;
      if (c > d) { d = c; trap = min(trap, 0.2 * da * db * dc + float(i) * 0.25); }
    }
    return d;
  }
  vec3 q = p - vec3(0.0, 0.0, 0.0);
  float sc = 1.0; mat2 m = rot(0.42 + 0.10 * sin(uBeat * PI / 16.0) + 0.05 * uBass);
  for (int i = 0; i < 6; i++) {
    q = abs(q) - vec3(0.62, 0.70, 0.55); q.xy = m * q.xy; q.xz = rot(0.35) * q.xz;
    q *= 1.42; sc *= 1.42; trap = min(trap, dot(q, q));
  }
  return (box(q, vec3(0.55, 0.12, 0.85))) / sc;
}
vec3 scene(vec2 p) {
  float z = uTravel * 0.34 + uSeed.y * 30.0, tr;
  vec3 ro = uSeed.x < 0.5 ? vec3(0.0 + 0.12 * sin(uBeat * PI / 16.0), 0.10 * cos(uBeat * PI / 12.0), z) : vec3(1.5 + 0.10 * sin(z), 1.5, z);
  vec3 rd = normalize(vec3(rot((uSeed.z - 0.5) * 3.0 + 0.15 * sin(uBeat * PI / 16.0)) * p, 1.25));
  rd.xz = rot(0.25 * sin(uBeat * PI / 20.0)) * rd.xz;
  float t = 0.02, d = 1.0; int n = 0; bool hit = false;
  for (int i = 0; i < 72; i++) { d = map(ro + rd * t, tr); if (d < 0.0012 * (1.0 + t * 1.5)) { hit = true; break; } t += d; n = i; if (t > 9.0) break; }
  float beam = mod(uBeat * 2.2, 8.8);
  vec3 col = mix(uA, uC, 0.3) * 0.25 * exp(-length(p) * 2.0);
  if (hit) {
    vec3 q = ro + rd * t; float x; vec2 e = vec2(0.002 * (1.0 + t), 0);
    vec3 nn = normalize(vec3(map(q + e.xyy, x) - d, map(q + e.yxy, x) - d, map(q + e.yyx, x) - d));
    float ao = 1.0 - float(n) / 80.0;
    float dif = max(0.0, dot(nn, normalize(vec3(-0.4, 0.8, -0.5)))), head = max(0.0, dot(nn, -rd));
    vec3 base = mix(uA, uB, smoothstep(0.1, 0.9, fract(tr * 1.7)));
    col = base * (0.10 + 0.55 * dif + 0.45 * head * exp(-t * 0.5)) * ao * ao;
    float zone = exp(-pow((t - beam) * 1.6, 2.0));
    col += mix(uA, uC, 0.5) * zone * (0.25 + head) * 1.4 * uEnergy;
    col += uC * smoothstep(0.12, 0.0, tr) * (0.3 + 1.4 * uKick);
    col *= exp(-t * 0.28);
  }
  col += uA * exp(-max(0.0, 6.0 - t) * 0.6) * 0.10 * (0.5 + 1.5 * uKick);
  return uBg + col * 1.7;
}
