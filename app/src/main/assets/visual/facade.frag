// An apartment block at night. Some lights never go out.
vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 0.35) * p;
  p.x *= 1.0 + 0.10 * p.y * (uSeed.y - 0.5);
  float n = mix(1.6, 3.4, uSeed.z);
  vec2 g = p * n * vec2(1.0, 0.82) + vec2(uSeed.w * 30.0, uTravel * 0.10), id = floor(g), q = fract(g);
  float h = hash(id), px = pix() * n;
  vec3 wall = mix(uA, uB, 0.5) * (0.020 + 0.012 * noise(g * 14.0)) + uA * 0.02 * smoothstep(0.05, 0.0, abs(q.y - 0.03));
  vec2 w = (q - vec2(0.5, 0.54)) / vec2(0.36, 0.34);
  float in_ = smoothstep(1.0 + px * 2.5, 1.0, max(abs(w.x), abs(w.y)));
  float period = 4.0, ph = uBeat / period + h * 7.0;
  float on = mix(step(0.42, hash(id + floor(ph) - 1.0)), step(0.42, hash(id + floor(ph))), smoothstep(0.0, 0.12, fract(ph)));
  vec3 c = h < 0.45 ? uA : h < 0.75 ? uB : mix(uC, uA, 0.35);
  float disco = h > 0.86 ? 0.35 + 1.3 * pulse(fract(uBeat + h), 2.0) : 1.0;
  vec3 room = c * (0.55 + 0.35 * w.y) * disco * (0.8 + 0.3 * noise(w * 1.5 + h * 20.0));
  float kind = hash(id + 21.0);
  if (kind < 0.30) {                       // a hanging lamp, swinging a little
    float sw = 0.10 * sin(uBeat * PI * 0.5 + h * 6.0);
    vec2 b = w - vec2((h - 0.5) * 0.7, 1.0); b.x += b.y * sw;
    float cord = abs(b.x) - 0.018, shade = max(abs(b.x) - 0.10 - 0.55 * (-0.62 - b.y), max(b.y + 0.62, -0.96 - b.y));
    room += mix(c, uC, 0.6) * exp(-length(b + vec2(0.0, 1.02)) * 3.2) * 0.9;
    room *= 1.0 - 0.85 * max(smoothstep(0.012, -0.012, cord) * step(-0.62, b.y), smoothstep(0.015, -0.015, shade));
  } else if (kind < 0.55) room *= 0.35 + 0.65 * smoothstep(-0.1, 0.1, sin(w.y * 24.0));                         // blinds
  else if (kind < 0.75) room *= 0.45 + 0.55 * smoothstep(0.35, 0.5, abs(w.x) + 0.06 * sin(w.y * 9.0) ) * 1.3 + 0.1 * sin(w.x * 30.0); // curtains
  else if (kind < 0.86) room *= 0.55 + 0.55 * smoothstep(0.03, 0.06, abs(fract(w.y * 1.5 + 0.2) - 0.5)) - 0.35 * step(0.5, hash(vec2(floor(w.x * 9.0), floor(w.y * 1.5 + 0.7)) + id * 9.0)) * step(fract(w.y * 1.5 + 0.7), 0.55); // shelves
  vec3 glass = uB * 0.05 * (1.0 + w.y) + uC * 0.05 * smoothstep(0.06, 0.0, abs(w.x + w.y * 0.5 - 0.3) - 0.10);
  vec3 win = mix(glass, room, on);
  float bar = min(abs(w.x), abs(w.y - 0.25)); win *= smoothstep(0.02, 0.05, bar + step(0.5, hash(id.xx + 3.0)) * 0.0);
  vec3 col = mix(wall, win, in_);
  col += c * on * 0.10 * exp(-max(0.0, length(max(abs(w) - 1.0, 0.0))) * 5.0) * (1.0 - in_);
  float sill = smoothstep(px, -px, box(q - vec2(0.5, 0.165), vec2(0.40, 0.018))); col = mix(col, uA * 0.10 + uC * 0.04, sill);
  return uBg + col * 1.7;
}
