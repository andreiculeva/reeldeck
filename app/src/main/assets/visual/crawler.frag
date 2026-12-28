// An eight-legged machine walking in time.
vec3 K[8]; vec3 F[8]; vec3 H[8];

void legs() {
  for (int i = 0; i < 8; i++) {
    float s = i < 4 ? 1.0 : -1.0, k = float(i < 4 ? i : i - 4);
    float a = mix(-0.95, 0.95, k / 3.0);
    float ph = fract(uBeat * 0.5 + 0.5 * mod(k + (s > 0.0 ? 0.0 : 1.0), 2.0));
    float swing = ph < 0.5 ? smoothstep(0.0, 0.5, ph) : 1.0 - (ph - 0.5) * 2.0;
    float up = ph < 0.5 ? sin(PI * ph * 2.0) * 0.45 : 0.0;
    vec3 out_ = vec3(s * cos(a), 0.0, sin(a));
    H[i] = vec3(s * 0.24, 0.06, 0.34 * sin(a));
    F[i] = out_ * 1.65 + vec3(0.0, -0.72 + up, (swing - 0.5) * 0.55);
    K[i] = mix(H[i], F[i], 0.42) + vec3(0.0, 0.92 + 0.3 * up, 0.0);
  }
}
float map(vec3 p, out float part) {
  float d = length((p - vec3(0, 0.12, -0.52)) / vec3(0.40, 0.34, 0.52)) - 1.0;
  d *= 0.34;
  float th = (length((p - vec3(0, 0.05, 0.16)) / vec3(0.28, 0.20, 0.32)) - 1.0) * 0.20;
  d = smin(d, th, 0.06);
  part = 0.0;
  float e = 9.0;
  for (int i = 0; i < 3; i++) { vec3 q = p - vec3((float(i) - 1.0) * 0.095, 0.15 - 0.02 * abs(float(i) - 1.0), 0.43); e = min(e, length(q) - 0.042); }
  float l = 9.0;
  for (int i = 0; i < 8; i++) {
    if ((i < 4) != (p.x > 0.0) && abs(p.x) > 0.3) continue;
    vec3 m = mix(K[i], F[i], 0.55) + (K[i] - H[i]) * 0.10;
    l = min(l, seg(p, H[i], K[i]) - 0.045);
    l = min(l, seg(p, K[i], m) - 0.034);
    l = min(l, seg(p, m, F[i]) - 0.020);
    l = min(l, length(p - K[i]) - 0.066);
  }
  if (l < d) { d = l; part = 1.0; }
  if (e < d) { d = e; part = 2.0; }
  return d;
}

vec3 scene(vec2 p) {
  legs();
  float yaw = uSeed.x * 6.28 + uBeat * PI / 32.0;
  float pitch = mix(0.12, 1.15, uSeed.y * uSeed.y);
  float dist = mix(3.6, 5.2, uSeed.z);
  vec3 ro = dist * vec3(sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch));
  vec3 f = normalize(vec3(0, -0.02, 0) - ro), r = normalize(cross(f, vec3(0, 1, 0))), u = cross(r, f);
  vec3 rd = normalize(p.x * r + p.y * u + 1.9 * f);
  float walk = uBeat * 0.5 * 0.55 * 2.0;
  float t = max(0.5, dist - 2.6), d = 1.0, part = 0.0, near = 1.0;
  bool hit = false;
  for (int i = 0; i < 70; i++) { d = map(ro + rd * t, part); near = min(near, d); if (d < 0.002) { hit = true; break; } t += d * 0.85; if (t > dist + 3.0) break; }
  vec3 col = uB * 0.05 * smoothstep(-0.6, 0.8, p.y);
  float fl = (-0.75 - ro.y) / rd.y;
  if (fl > 0.0 && (!hit || fl < t)) {
    vec3 q = ro + rd * fl;
    vec2 g = (q.xz + vec2(0.0, walk)) * 1.3, w = fwidth(g);
    vec2 e = abs(fract(g) - 0.5);
    float line = max(smoothstep(0.5 - 1.5 * w.x - 0.01, 0.5, e.x), smoothstep(0.5 - 1.5 * w.y - 0.01, 0.5, e.y));
    float shadow = 1.0; float dd = 9.0, pp;
    for (int i = 0; i < 10; i++) { vec3 s = q + vec3(0.25, 0.9, 0.15) * (0.03 + float(i) * 0.12); shadow = min(shadow, 9.0 * map(s, pp) / (0.2 + float(i) * 0.12)); }
    shadow = clamp(shadow, 0.0, 1.0);
    float ring = exp(-pow((length(q.xz) - fract(uBeat) * 4.0) * 2.2, 2.0)) * pulse(fract(uBeat), 1.2);
    col = (uA * 0.16 + uA * line * 0.55 + uB * ring * 0.9) * mix(0.10, 1.0, shadow) * exp(-dot(q.xz, q.xz) * 0.06);
    hit = false;
  }
  if (hit) {
    vec3 q = ro + rd * t; float pp;
    vec2 e = vec2(0.002, 0);
    vec3 n = normalize(vec3(map(q + e.xyy, pp) - d, map(q + e.yxy, pp) - d, map(q + e.yyx, pp) - d));
    float up = max(0.0, dot(n, normalize(vec3(0.3, 1.0, 0.2)))), fres = pow(1.0 - max(0.0, dot(n, -rd)), 3.0);
    col = mix(uA, uC, 0.3) * (0.015 + 0.40 * up * up) + uB * fres * 1.2 + uC * pow(max(0.0, dot(reflect(rd, n), normalize(vec3(0.3, 1.0, 0.2)))), 30.0) * 0.8;
    if (part < 0.5) { float band = smoothstep(0.02, 0.0, abs(fract(q.z * 7.0) - 0.5) - 0.06); col += uA * band * step(q.z, -0.1) * (0.3 + 1.6 * uKick); }
    if (part > 1.5) col = uA * (0.8 + 2.4 * uKick) + uC * 0.4;
  }
  return uBg + col * 1.3;
}
