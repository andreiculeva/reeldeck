// Mushrooms bobbing in a dark wood.
float hh, lane; vec2 cid;
float map(vec3 p, out float part) {
  vec2 c = floor(p.xz / 1.5 + 0.5); cid = c; hh = hash(c + 9.0); vec3 q = p; q.xz -= c * 1.5 + (vec2(hh, hash(c + 3.0)) - 0.5) * 0.55;
  float s = 0.55 + 0.65 * hash(c + 5.0), bob = pulse(fract(uBeat * (hh < 0.5 ? 1.0 : 0.5) + 0.0), 1.6) * (0.5 + 0.5 * uEnergy);
  q /= s; float H = 0.95 + 0.10 * sin(uBeat * PI + hh * 6.0) - 0.16 * bob; q.x += 0.10 * q.y * q.y * sin(uBeat * PI * 0.5 + hh * 6.0);
  float stem = max(length(q.xz) - 0.10 - 0.05 * (1.0 - clamp(q.y / H, 0.0, 1.0)) , q.y - H);
  vec3 k = q - vec3(0, H - 0.05, 0); float w = 1.0 + 0.16 * bob; float cap = (length(k / vec3(0.52 * w, 0.42 / w, 0.52 * w)) - 1.0) * 0.38; cap = max(cap, -(k.y + 0.02 + 0.10 * dot(k.xz, k.xz)));
  part = cap < stem ? 1.0 : 0.0; float d = min(stem, cap) * s * 0.72;
  if (abs(c.x - lane) < 0.5) d = 0.45;   // a path for the camera
  float g = p.y - 0.05 * noise(p.xz * 2.5); if (g < d) { d = g; part = 2.0; } return d;
}
vec3 scene(vec2 p) {
  float z = uTravel * 0.32; lane = floor(uSeed.x * 9.0); vec3 ro = vec3(0.12 * sin(z * 0.6) + lane * 1.5, 0.75 + 0.7 * uSeed.y, z), rd = normalize(vec3(p, 1.35)); rd.yz = rot(0.05 - 0.28 * uSeed.y) * rd.yz; rd.xz = rot((uSeed.z - 0.5) * 0.9) * rd.xz;
  float t = 0.35, d = 1.0, part = 0.0; bool hit = false; vec3 glow = vec3(0.0);
  for (int i = 0; i < 80; i++) { vec3 q = ro + rd * t; d = map(q, part); if (d < 0.0018 * (1.0 + t)) { hit = true; break; } t += min(d * 0.85, 0.45); if (t > 11.0) break; }
  vec3 col = mix(uB, uA, 0.3) * (0.05 + 0.10 * noise(p * 2.0 + uTravel * 0.1)) * (1.2 - p.y * 0.4);
  if (hit) {
    vec3 q = ro + rd * t; float h = hh, pp; vec2 id = cid, e = vec2(0.004, 0);
    vec3 n = normalize(vec3(map(q + e.xyy, pp) - d, map(q + e.yxy, pp) - d, map(q + e.yyx, pp) - d));
    float top = max(0.0, dot(n, normalize(vec3(-0.4, 0.9, -0.4)))), fr = pow(1.0 - max(0.0, dot(n, -rd)), 3.0), beat = pulse(fract(uBeat + h), 1.8); vec3 c = part > 1.5 ? uB * 0.4 : h < 0.55 ? uA : h < 0.85 ? uB : uC;
    vec3 s;
    if (part > 1.5) s = mix(uB, uA, 0.4) * (0.03 + 0.10 * top) * (0.6 + 0.8 * noise(q.xz * 7.0));
    else if (part > 0.5) { vec3 k = q * 6.5; vec2 f = fract(k.xz + 0.4 * k.y) - 0.5; float dotm = smoothstep(0.32, 0.24, length(f)) * step(0.3, hash(floor(k.xz + 0.4 * k.y))) * step(0.05, n.y); s = c * (0.10 + 0.75 * top) + c * (0.25 + 1.2 * beat) * smoothstep(0.1, -0.5, n.y); s = mix(s, uC * (0.35 + 0.7 * top + 0.5 * beat), dotm); }
    else s = mix(uC, c, 0.45) * (0.12 + 0.35 * top + 0.25 * fr) + c * 0.35 * beat * smoothstep(0.2, 0.9, q.y);
    col = mix(col, s + c * fr * 0.35, exp(-t * 0.20));
  }
  vec2 g = p * 6.0 + vec2(uTravel * 0.2, uTravel * 0.5), id2 = floor(g), f2 = fract(g) - 0.5 - (vec2(hash(id2), hash(id2 + 3.0)) - 0.5) * 0.7; col += uC * exp(-dot(f2, f2) * 500.0) * step(0.7, hash(id2 + 8.0)) * (0.4 + 0.8 * uHat);
  return uBg + col * 1.7;
}
