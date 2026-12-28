// Meshing gears that turn one tooth per beat.
float gear(vec2 p, float R, float teeth, float ang) {
  float r = length(p), a = atan(p.y, p.x) + ang;
  float t = abs(fract(a / (2.0 * PI) * teeth) - 0.5) * 2.0;       // 0 mid gap, 1 mid tooth
  return r - R - 0.055 * smoothstep(0.32, 0.62, t) + 0.0275;
}
vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 1.2) * p * mix(0.75, 1.5, uSeed.y) + vec2(uTravel * 0.03, 0.0) + uSeed.zw * 6.0;
  float px = pix() * mix(0.75, 1.5, uSeed.y);
  float turn = stepBeat(1.0) * 2.0 * PI / 20.0;
  vec3 col = uA * 0.018 * (0.6 + 0.8 * noise(p * 8.0));
  vec3 L = normalize(vec3(-0.5, 0.7, 0.55));
  for (int layer = 0; layer < 2; layer++) {
    float s = layer == 0 ? 1.0 : 1.0;
    vec2 q0 = p + (layer == 0 ? vec2(0.5) : vec2(0.0));
    vec2 id = floor(q0), q = fract(q0) - 0.5;
    float chk = mod(id.x + id.y, 2.0) * 2.0 - 1.0, h = hash(id + float(layer) * 40.0);
    if (layer == 0 && h < 0.45) continue;
    float R = layer == 0 ? 0.30 : 0.5, teeth = layer == 0 ? 14.0 : 20.0;
    float ang = turn * chk * (layer == 0 ? -1.4 : 1.0) + (chk > 0.0 ? PI / teeth : 0.0);
    float d = gear(q, R, teeth, ang);
    float r = length(q), a = atan(q.y, q.x) + ang;
    float spokes = h < 0.5 ? 5.0 : 6.0;
    float hole = max(abs(r - R * 0.56) - R * 0.20, 0.10 - abs(sin(a * spokes * 0.5)) * r * 1.2);
    if (h > 0.8) hole = 9.0;
    float hub = r - R * 0.16;
    float body = max(d, -hole);
    float e = 0.012;
    float bev = smoothstep(-0.035, 0.0, body);
    vec2 n = q / max(r, 1e-3);
    float lit = 0.35 + 0.65 * max(0.0, dot(normalize(vec3(n * bev * 1.4, 1.0)), L));
    float brush = pow(abs(cos(a * 1.0 - ang - 0.8)), 18.0) + 0.5 * pow(abs(cos(a - ang + 0.7)), 30.0);
    vec3 c = h < 0.55 ? uA : h < 0.8 ? uB : mix(uC, uA, 0.4);
    float shadow = layer == 1 ? smoothstep(0.10, -0.02, gear(q + vec2(-0.03, 0.04), R, teeth, ang)) : smoothstep(0.08, 0.0, gear(q + vec2(-0.02, 0.03), R, teeth, ang));
    col *= 1.0 - 0.75 * shadow * step(-0.001, body);
    vec3 metal = c * (0.10 + 0.55 * lit * lit + 0.75 * brush * lit) * (layer == 0 ? 0.55 : 1.0) * (0.8 + 0.6 * uKick);
    metal += uC * smoothstep(0.012, 0.0, abs(body + 0.008)) * 0.25;
    col = mix(col, metal, smoothstep(px, -px, body));
    col = mix(col, c * 0.12 + uC * 0.25 * lit, smoothstep(px, -px, hub));
    col = mix(col, uBg, smoothstep(px, -px, r - R * 0.075));
  }
  return uBg + col * 1.6;
}
