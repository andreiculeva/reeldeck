// A ringed giant and its moons.
vec3 scene(vec2 p) {
  float px = pix(), t = uTravel * 0.12;
  vec3 col = vec3(0.0);
  for (int k = 0; k < 3; k++) {
    vec2 g = p * (7.0 + 6.0 * float(k)) + uSeed.yz * 50.0 + vec2(t * 0.25 * float(k + 1), 0.0), id = floor(g);
    vec2 f = fract(g) - 0.5 - (vec2(hash(id), hash(id + 9.0)) - 0.5) * 0.8;
    float h = hash(id + 33.0);
    col += uC * exp(-dot(f, f) * 900.0) * step(0.72, h) * (0.5 + 1.8 * uHat * step(0.9, h));
  }
  col += mix(uB, uA, fbm(p * 0.9 + 4.0)) * pow(fbm(p * 1.2 + uSeed.x * 20.0), 3.0) * 0.7;
  vec2 c = (uSeed.xy - 0.5) * vec2(0.9, 0.4);
  float R = mix(0.42, 0.85, uSeed.z);
  vec2 q = rot(0.45) * (p - c);
  float r = length(q) / R;
  vec3 L = normalize(vec3(-0.75, 0.35, 0.45));
  // Ring in the equatorial plane
  vec2 e = vec2(q.x, q.y / 0.24) / R;
  float er = length(e);
  float bands = 0.35 + 0.65 * noise(vec2(er * 26.0, 3.0)) * step(0.06, abs(er - 1.78));
  float ringM = smoothstep(1.32, 1.36, er) * smoothstep(2.22, 2.16, er) * bands;
  float shadow = 1.0 - 0.85 * smoothstep(1.02, 0.95, length(q - vec2(0.75, -0.35) * R * clamp(dot(q, vec2(0.9, -0.4)) / R, 0.0, 3.0)) / R) * step(0.0, dot(q, vec2(0.9, -0.42)));
  vec3 ringC = mix(uB, uC, 0.35 + 0.4 * noise(vec2(er * 13.0, 8.0))) * ringM * shadow * 0.75;
  if (q.y > 0.0) col = mix(col, ringC, ringM * 0.9);
  if (r < 1.02) {
    vec3 n = vec3(q / R, sqrt(max(0.0, 1.0 - r * r)));
    float lat = n.y * 5.0 + 0.7 * fbm(vec2(n.x * 1.6 / max(n.z, 0.3) + t * 2.0, n.y * 5.0));
    float b = noise(vec2(lat * 1.5, 2.0)) * 0.6 + 0.4 * fbm(vec2(atan(n.x, n.z) * 2.0 + t * 1.5, lat * 1.6));
    vec3 surf = mix(uA * 0.55, mix(uA, uC, 0.35), smoothstep(0.3, 0.7, b));
    surf = mix(surf, uB, smoothstep(0.62, 0.8, noise(vec2(lat * 0.8, 40.0))) * 0.7);
    float dif = max(0.0, dot(n, L));
    vec3 body = surf * (0.012 + 1.25 * dif) + mix(uA, uC, 0.4) * pow(1.0 - n.z, 3.0) * smoothstep(-0.3, 0.6, dot(n, L)) * 0.9;
    col = mix(col, body, smoothstep(1.0 + px / R, 1.0 - px / R, r));
  }
  col += uA * exp(-max(0.0, r - 1.0) * 7.0) * step(1.0, r) * (0.10 + 0.45 * uKick) * smoothstep(-0.8, 0.9, dot(normalize(q), L.xy));
  if (q.y <= 0.0) col = mix(col, ringC / max(shadow, 0.15), ringM * 0.92);
  for (int i = 0; i < 2; i++) {
    float a = stepBeat(4.0) * 0.55 * float(i + 1) + float(i) * 2.4 + uSeed.w * 6.0;
    vec2 m = q - vec2(cos(a), sin(a) * 0.24) * R * (2.55 + 0.6 * float(i));
    float mr = 0.055 + 0.03 * float(i), l = length(m) / mr;
    if (sin(a) < 0.0 || r > 1.0) { vec3 n = vec3(m / mr, sqrt(max(0.0, 1.0 - l * l))); col = mix(col, mix(uC, uB, 0.3) * (0.02 + max(0.0, dot(n, L))) * (0.6 + 0.6 * noise(m * 60.0)), smoothstep(1.0 + px / mr, 1.0 - px / mr, l)); }
  }
  return uBg + col * 1.25;
}
