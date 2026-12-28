// Pendulums of different lengths drifting in and out of step.
vec3 scene(vec2 p) {
  float px = pix(); vec3 col = mix(uB, uA, 0.4) * 0.05 * (1.2 + p.y); vec2 full = uRes / min(uRes.x, uRes.y); bool top = uSeed.x < 0.5; float N = 17.0;
  if (top) {
    for (int i = 0; i < 17; i++) { float f = float(i), k = f / (N - 1.0), L = 0.45 + 1.15 * k, a = 0.62 * cos(uBeat * PI * (1.0 - 0.030 * f)); vec2 o = vec2(0.0, full.y + 0.02), b = o + L * vec2(sin(a), -cos(a)) * (full.y > 1.2 ? 1.5 : 1.0); float d = seg(p, o, b); vec3 c = mix(uA, uB, k); col += c * smoothstep(0.0025 + px, 0.0, d) * 0.35; float R = 0.055 + 0.02 * k; vec2 q = (p - b) / R; float r = length(q); float dif = max(0.0, dot(vec3(q, sqrt(max(0.0, 1.0 - r * r))), normalize(vec3(-0.5, 0.7, 0.6)))); float hit = pow(abs(cos(uBeat * PI * (1.0 - 0.030 * f))), 0.0); col = mix(col, c * (0.12 + 0.95 * dif) + uC * pow(min(dif, 1.0), 20.0) * 0.8 + c * 0.5 * uKick, smoothstep(R + px, R - px, r * R)); col += c * exp(-max(0.0, r - 1.0) * 2.2) * 0.10 * step(1.0, r); }
    return uBg + col * 1.35;
  }
  // The same idea as a line of beads, with trails
  float n = 25.0, x = (p.x / full.x * 0.5 + 0.5) * n, id = floor(x);
  for (int j = -1; j <= 1; j++) { float f = id + float(j); if (f < 0.0 || f >= n) continue; vec2 c0 = vec2(((f + 0.5) / n * 2.0 - 1.0) * full.x, 0.0); float R = full.x / n * 0.78; vec3 c = mix(uA, uB, f / n);
    for (int k = 9; k >= 0; k--) { float tb = uBeat - float(k) * 0.045; float y = 0.74 * full.y * cos(tb * PI * (1.0 + 0.035 * f)); vec2 q = (p - c0 - vec2(0.0, y)) / R; float r = length(q), fade = 1.0 - float(k) / 10.0; if (k > 0) col += c * smoothstep(1.0, 0.6, r) * 0.10 * fade; else { float dif = max(0.0, dot(vec3(q, sqrt(max(0.0, 1.0 - r * r))), normalize(vec3(-0.5, 0.7, 0.6)))); col = mix(col, c * (0.15 + 0.95 * dif) + uC * pow(min(dif, 1.0), 20.0) + c * 0.5 * uKick, smoothstep(1.0 + px / R, 1.0 - px / R, r)); } } }
  return uBg + col * 1.35;
}
