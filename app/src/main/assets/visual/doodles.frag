// Pen drawings that wobble like a flip book.
float pen(float d, float w) { return smoothstep(w + pix(), w - pix() * 0.5, d); }

float draw(vec2 p, float pick, float t, float w) {
  float k = floor(pick * 12.0), r = length(p), a = atan(p.y, p.x), d = 9.0;
  if (k < 1.0) {                                        // spiral
    float s = r * 3.6 - a / (2.0 * PI) + t; d = abs(fract(s) - 0.5) / 3.6; return pen(d, w) * smoothstep(0.86, 0.84, r);
  } else if (k < 2.0) {                                 // star
    float s = PI / 5.0, b = mod(a - PI * 0.5 + s, 2.0 * s) - s; vec2 q = r * vec2(cos(b), abs(sin(b))); return pen(seg(q, vec2(0.86, 0.0), vec2(0.27, 0.27)), w);
  } else if (k < 3.0) {                                 // lightning
    d = min(seg(p, vec2(0.15, 0.85), vec2(-0.38, -0.02)), seg(p, vec2(-0.38, -0.02), vec2(0.04, 0.02))); d = min(d, seg(p, vec2(0.04, 0.02), vec2(-0.20, -0.85))); d = min(d, seg(p, vec2(-0.20, -0.85), vec2(0.42, 0.18))); d = min(d, seg(p, vec2(0.42, 0.18), vec2(0.05, 0.16))); d = min(d, seg(p, vec2(0.05, 0.16), vec2(0.15, 0.85)));
  } else if (k < 4.0) {                                 // heart
    vec2 q = vec2(abs(p.x), p.y) - vec2(0.36, 0.28); float b = atan(q.y, q.x); d = b > -0.731 && b < 2.69 ? abs(length(q) - 0.40) : 9.0; d = min(d, seg(vec2(abs(p.x), p.y), vec2(0.658, 0.013), vec2(0.0, -0.72)));
  } else if (k < 5.0) {                                 // two notes
    vec2 e = rot(-0.4) * (p - vec2(-0.45, -0.52)), g = rot(-0.4) * (p - vec2(0.38, -0.38)); float fillN = max(pen(length(e * vec2(1.0, 1.45)) - 0.20, 0.0), pen(length(g * vec2(1.0, 1.45)) - 0.20, 0.0));
    d = min(seg(p, vec2(-0.27, -0.48), vec2(-0.27, 0.62)), seg(p, vec2(0.56, -0.34), vec2(0.56, 0.78))); d = min(d, min(seg(p, vec2(-0.27, 0.62), vec2(0.56, 0.78)), seg(p, vec2(-0.27, 0.46), vec2(0.56, 0.62)))); return max(fillN, pen(d, w * 1.1));
  } else if (k < 6.0) {                                 // sun
    float b = abs(mod(a + t * 0.6, PI / 6.0) - PI / 12.0); vec2 q = r * vec2(cos(b), sin(b)); d = min(abs(r - 0.40), seg(q, vec2(0.56, 0.0), vec2(0.86, 0.0)));
  } else if (k < 7.0) {                                 // crown
    vec2 q = vec2(abs(p.x), p.y); d = min(seg(q, vec2(0.0, 0.62), vec2(0.36, -0.02)), seg(q, vec2(0.36, -0.02), vec2(0.78, 0.42))); d = min(d, seg(q, vec2(0.78, 0.42), vec2(0.60, -0.55))); d = min(d, min(seg(q, vec2(0.0, -0.55), vec2(0.60, -0.55)), abs(length(q - vec2(0.0, 0.72)) - 0.07)));
  } else if (k < 8.0) {                                 // ringed planet
    vec2 q = rot(0.4) * p; float len = length(q * vec2(1.0, 3.6)), ring = abs(len - 0.86) * len / max(length(q * vec2(1.0, 12.96)), 0.01); d = abs(r - 0.46); float back = r < 0.46 && q.y > 0.0 ? 0.0 : 1.0; return max(pen(d, w), pen(ring, w) * back);
  } else if (k < 9.0) {                                 // cassette
    d = abs(box(p, vec2(0.80, 0.50)) - 0.05); vec2 q = vec2(abs(p.x) - 0.34, p.y); d = min(d, abs(length(q) - 0.15)); d = min(d, abs(box(p, vec2(0.58, 0.22)) - 0.04)); d = min(d, seg(vec2(abs(p.x), p.y), vec2(0.42, -0.55), vec2(0.34, -0.36))); d = min(d, seg(vec2(abs(p.x), p.y), vec2(0.0, -0.36), vec2(0.34, -0.36)));
  } else if (k < 10.0) {                                // eye
    vec2 q = vec2(p.x, abs(p.y)); d = abs(length(q + vec2(0.0, 0.62)) - 1.04); d = q.x * q.x < 0.70 ? d : 9.0; return max(max(pen(d, w), pen(abs(r - 0.28), w)), max(pen(r - 0.10, 0.0), pen(seg(rot(clamp(floor(p.x * 3.4 + 0.5), -2.0, 2.0) * 0.32) * vec2(p.x, p.y), vec2(0.0, 0.54), vec2(0.0, 0.74)), w) * step(0.0, p.y)));
  } else if (k < 11.0) {                                // squiggle arrow
    float y = 0.22 * sin(p.x * 9.0 + t * 3.0); d = abs(p.y - y) / sqrt(1.0 + pow(1.98 * cos(p.x * 9.0 + t * 3.0), 2.0)); d = abs(p.x + 0.12) < 0.68 ? d : 9.0; float ty = 0.22 * sin(0.56 * 9.0 + t * 3.0); d = min(d, min(seg(p, vec2(0.84, ty), vec2(0.56, ty + 0.24)), min(seg(p, vec2(0.84, ty), vec2(0.56, ty - 0.24)), seg(p, vec2(0.52, ty), vec2(0.84, ty)))));
  } else {                                              // cube
    vec2 o = vec2(0.26, 0.24); d = min(abs(box(p + o * 0.5, vec2(0.46))), 9.0); vec2 q = p - o * 0.5; float b2 = abs(box(q, vec2(0.46))); d = min(d, max(b2, -(max(p.x + o.x * 0.5 - 0.46, p.y + o.y * 0.5 - 0.46)))); vec2 c = vec2(0.46); d = min(d, min(seg(p, c - o * 0.5, c + o * 0.5), min(seg(p, vec2(-c.x, c.y) - o * 0.5, vec2(-c.x, c.y) + o * 0.5), seg(p, vec2(c.x, -c.y) - o * 0.5, vec2(c.x, -c.y) + o * 0.5))));
  }
  return pen(d, w);
}

vec3 scene(vec2 p) {
  bool paper = uSeed.x < 0.45; float px = pix();
  vec3 ground = paper ? mix(uC, uA, 0.07) * (0.70 + 0.05 * noise(p * 70.0)) : uBg + uB * (0.030 + 0.025 * noise(p * 5.0) + 0.02 * noise(p * 60.0));
  vec3 col = ground;
  float ruled = smoothstep(px * 1.6, 0.0, abs(fract(p.y * 5.0) - 0.5) / 5.0);
  if (paper) col = mix(col, uB, ruled * 0.25);
  vec2 boil = vec2(noise(vec3(p * 5.0, uBeat * 1.0)), noise(vec3(p * 5.0 + 20.0, uBeat * 1.0))) - 0.5;
  for (int k = 0; k < 2; k++) {
    float n = (k == 0 ? 1.9 : 0.95) * mix(0.8, 1.25, uSeed.y);
    vec2 g = (p + boil * 0.035) * n + uSeed.zw * 20.0 + vec2(float(k) * 0.4, uTravel * 0.03 * float(k + 1));
    g.x += 0.5 * mod(floor(g.y), 2.0);
    vec2 id = floor(g); float h = hash(id + float(k) * 31.0);
    if (h < (k == 0 ? 0.35 : 0.30)) continue;
    float pop = 1.0 + 0.16 * pulse(fract(uBeat + step(0.5, fract(h * 9.0)) * 0.5), 2.2);
    vec2 q = rot((h - 0.6) * 1.6 + 0.10 * sin(uBeat * PI * 0.5 + h * 9.0)) * (fract(g) - 0.5) * 2.0 * 1.12 / pop;
    float w = (k == 0 ? 0.030 : 0.036);
    float ink = draw(q, fract(h * 17.0), uBeat * 0.25, w * (0.8 + 0.5 * noise(q * 6.0)));
    // A flat patch of colour, printed slightly out of register
    vec2 o = q - vec2(0.10, -0.08); float blob = smoothstep(0.03, -0.03, length(o * (1.0 + 0.15 * sin(atan(o.y, o.x) * 3.0 + h * 9.0))) - 0.62);
    vec3 c = fract(h * 29.0) < 0.55 ? uA : uB;
    if (k == 1) col = mix(col, c * (paper ? 0.9 : 0.55), blob * step(0.35, fract(h * 41.0)));
    vec3 line = paper ? uBg * 1.5 : (k == 0 ? c * 0.55 : mix(uC, c, 0.15) * (0.85 + 0.5 * uKick));
    col = mix(col, line, ink * (k == 0 && paper ? 0.35 : 1.0));
  }
  return col;
}
