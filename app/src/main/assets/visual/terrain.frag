// Mountains drawn with glowing contour lines.
float ground(vec2 p) { float h = 0.0, a = 0.5; p *= 0.55; for (int i = 0; i < 4; i++) { float n = noise(p); h += a * n * n * 1.6; p = mat2(1.6, 1.2, -1.2, 1.6) * p + 7.1; a *= 0.46; } return h * 1.7; }
vec3 scene(vec2 p) {
  float z = uTravel * 0.75 + uSeed.x * 90.0; vec2 path = vec2(1.6 * sin(z * 0.13), z);
  vec3 ro = vec3(path.x, 1.65 + 0.35 * uSeed.y, path.y);
  float roll = 0.18 * cos(z * 0.13); vec3 rd = normalize(vec3(rot(roll) * p, 1.35)); rd.yz = rot(0.16 + 0.12 * uSeed.w) * rd.yz; rd.xz = rot(-0.22 * cos(z * 0.13)) * rd.xz;
  float t = 0.1, d = 0.0; bool hit = false;
  for (int i = 0; i < 70; i++) { vec3 q = ro + rd * t; d = q.y - ground(q.xz); if (d < 0.004 * t) { hit = true; break; } t += max(0.02, d * 0.45); if (t > 16.0 || q.y > 3.2) break; }
  vec2 s = p - vec2(0.45 * (uSeed.z - 0.5) * 2.0, 0.48); float sr = length(s), px = pix();
  vec3 sky = mix(uB, uA, 0.35) * 0.20 * exp(-max(0.0, p.y + 0.1) * 1.4) + mix(uA, uC, 0.4) * smoothstep(0.24 + px, 0.24 - px, sr) * (0.9 + 0.5 * uKick) + uA * exp(-max(0.0, sr - 0.24) * 5.0) * 0.22;
  if (!hit) return uBg + sky;
  vec3 q = ro + rd * t; float h = ground(q.xz), e = 0.03;
  vec3 n = normalize(vec3(ground(q.xz - vec2(e, 0)) - ground(q.xz + vec2(e, 0)), 2.0 * e, ground(q.xz - vec2(0, e)) - ground(q.xz + vec2(0, e))));
  float dif = max(0.0, dot(n, normalize(vec3(0.5, 0.45, 0.6)))), v = h * 9.0, w = fwidth(v) + 1e-3;
  float line = smoothstep(w * 1.4 + 0.02, 0.0, abs(fract(v) - 0.5)) * smoothstep(1.2, 0.3, w), big = step(mod(floor(v), 4.0), 0.5);
  float scan = exp(-pow((t - mod(uBeat * 3.0, 12.0)) * 1.2, 2.0));
  vec3 col = mix(uB, uA, smoothstep(0.2, 1.2, h)) * (0.02 + 0.32 * dif * dif) + mix(uA, uC, big * 0.6) * line * (0.35 + 0.35 * big + 1.8 * scan);
  col += uA * scan * 0.10 * uEnergy;
  return uBg + mix(sky * 0.8, col * 1.3, exp(-t * t * 0.010));
}
