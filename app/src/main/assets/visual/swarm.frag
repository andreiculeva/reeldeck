// Shoals of fish turning together.
vec3 scene(vec2 p) {
  float t = uTravel * 0.5;
  vec3 col = uB * 0.05 * (1.0 + p.y) + uA * 0.03;
  col += uB * 0.12 * pow(max(0.0, noise(vec2(p.x * 2.0 + p.y * 0.6, t * 0.4))), 3.0) * smoothstep(-1.0, 1.0, p.y);
  for (int k = 0; k < 4; k++) {
    float fk = float(k), s = mix(9.5, 2.6, fk / 3.0) * mix(0.8, 1.25, uSeed.x);
    float turn = 0.5 * sin(t * 0.35 + fk * 0.6 + uSeed.y * 6.0) + (uSeed.z - 0.5) * 5.0;
    vec2 q = rot(-turn) * p;
    q.y += 0.16 * sin(q.x * 1.6 - t * 0.8 + fk);
    vec2 g = q * s * vec2(0.62, 1.25) - vec2(t * (0.7 + 0.35 * fk), 0.0);
    g.x += 0.5 * mod(floor(g.y), 2.0);
    vec2 id = floor(g), f = fract(g) - 0.5;
    float h = hash(id + fk * 31.0);
    if (h < 0.35) continue;
    f += (vec2(hash(id + 5.0), hash(id + 8.0)) - 0.5) * vec2(0.20, 0.35);
    f = f / vec2(0.62, 1.25) * 1.05;
    f.y += 0.05 * sin(f.x * 7.0 - uBeat * PI * 2.0 - h * 6.0) * (0.5 - f.x);
    float body = abs(f.y) - 0.15 * pow(max(0.0, 1.0 - pow((f.x - 0.06) / 0.40, 2.0)), 0.8);
    body = max(body, abs(f.x - 0.06) - 0.37);
    float tail = max(abs(f.y) - (-f.x - 0.26) * 0.75, -f.x - 0.52);
    tail = max(tail, f.x + 0.26);
    float px = pix() * s * 1.1;
    float d = min(body, tail);
    float m = smoothstep(px, -px, d);
    float shine = smoothstep(0.10, -0.12, f.y) ;
    float flash_ = pulse(fract(uBeat + dot(id, vec2(0.07, 0.11))), 2.5);
    vec3 c = mix(h < 0.8 ? uA : uB, uC, 0.18 + 0.55 * flash_);
    c *= (0.18 + 0.27 * fk) * (0.45 + 0.9 * (1.0 - shine)) * (0.7 + 0.9 * flash_);
    float eye = length(f - vec2(0.30, 0.02)) - 0.022;
    c = mix(c, uBg, smoothstep(px, -px, eye));
    col = mix(col, c, m);
  }
  return uBg + col * 1.4;
}
