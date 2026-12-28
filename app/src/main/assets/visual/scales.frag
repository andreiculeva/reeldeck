// Overlapping scales that lift as a wave passes.
vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 3.0) * p * mix(2.6, 5.5, uSeed.y) + vec2(0.0, uTravel * 0.15) + uSeed.zw * 20.0;
  float px = pix() * 4.0; vec3 col = uBg;
  // Rows from back to front
  float ry = floor(p.y * 2.0);
  for (int k = 2; k >= -1; k--) {
    float row = ry + float(k); vec2 q = p - vec2(0.5 * mod(row, 2.0), row * 0.5);
    float id = floor(q.x); q.x = fract(q.x) - 0.5;
    float h = hash(vec2(id, row)); vec2 wpos = vec2(id, row * 0.5);
    float lift = pulse(fract(uBeat * 0.5 - (wpos.x * 0.06 + wpos.y * 0.10)), 1.6) * (0.5 + uKick);
    vec2 e = vec2(q.x * 1.0, (q.y - 0.20) * (0.92 - 0.16 * lift));
    float d = max(length(e * vec2(1.05, 0.85)) - 0.56, 0.0) + max(0.0, abs(q.x) - 0.5);
    float m = smoothstep(px * 0.7, 0.0, d); if (m <= 0.0 || q.y > 0.7) continue;
    float down = clamp((0.55 - e.y) / 1.1, 0.0, 1.0);
    float ridge = exp(-abs(q.x) * 22.0);
    float phase = down * 1.4 + h * 0.5 + 0.9 * lift + 0.25 * sin(wpos.x * 0.5 + wpos.y * 0.3 + uBeat * PI / 8.0);
    vec3 c = mix(uA, uB, 0.5 + 0.5 * sin(phase * 4.0)); c = mix(c, uC, 0.55 * pow(down, 3.0) * (0.4 + lift));
    float edge = smoothstep(0.50, 0.56, length(e * vec2(1.05, 0.85)));
    vec3 s = c * (0.10 + 0.80 * down * down + 0.55 * lift) * (0.85 + 0.15 * sin(e.y * 40.0)) + mix(c, uC, 0.4) * ridge * 0.22 + uC * edge * 0.35;
    float ao = smoothstep(-0.05, 0.30, 0.56 - length(vec2(q.x, q.y - 0.72) * vec2(1.05, 0.85)) + 0.25);
    col = mix(col * (1.0 - 0.45 * m), s, m);
  }
  return uBg + col * 1.2;
}
