// Curved metal ribs with light leaking between them and faceted studs that open on the kick.
vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 0.9) * p;
  float bend = mix(0.10, 0.34, uSeed.y) * (uSeed.z < 0.5 ? 1.0 : -1.0);
  float zoom = mix(4.2, 7.0, uSeed.w);
  float depth = 1.0 / (1.0 + 0.10 * p.x * p.x);
  float y = (p.y + bend * p.x * p.x) * zoom * depth + uTravel * 0.10;
  float x = p.x * (1.0 + 0.10 * p.x * p.x) + uSeed.w * 30.0;
  float row = floor(y), v = fract(y);
  float px = fwidth(y) + 1e-4;
  float h = hash(vec2(row, 3.0));

  // Rib profile: lit on top, rolling into shadow
  float slope = cos(v * PI);
  float metal = 0.05 + 0.20 * pow(max(0.0, slope), 3.0) + 0.10 * pow(max(0.0, slope), 30.0);
  metal *= 0.7 + 0.5 * h;
  float seg = floor(x * (1.5 + 3.0 * h) + row * 0.37);
  metal *= 0.72 + 0.5 * hash(vec2(seg, row));
  // Fine machined grooves
  metal *= 0.86 + 0.14 * smoothstep(-0.3, 0.3, sin(v * 38.0));
  vec3 steel = mix(uA, vec3(dot(uA, vec3(0.3, 0.5, 0.2))), 0.55);
  vec3 col = mix(steel, uC, 0.25) * metal * 1.5;

  // Light leaking through the gap under each rib, chasing along x
  float dir = h < 0.5 ? 1.0 : -1.0;
  float run = noise(vec2(x * 1.6 + dir * uTravel * 0.9, row * 7.3));
  run = smoothstep(0.42 - 0.15 * uEnergy, 0.85, run);
  float leak = exp(-(1.0 - v) * 9.0) + 0.8 * exp(-v * 16.0);
  float beatRow = pulse(fract(uBeat - row * 0.125), 4.0);
  float power = run * (0.45 + 1.1 * uBass) + 0.8 * beatRow * uKick;
  col += mix(uA, uC, 0.18 + 0.4 * run) * leak * power * 1.7;
  float slit = smoothstep(0.05 + px, 0.05 - px, min(v, 1.0 - v));
  col += mix(uA, uC, 0.7) * slit * power * 1.6;

  // Short status lights
  float led = step(0.90, hash(vec2(floor(x * 9.0), row * 3.0 + floor(uBeat * 2.0)))) * step(abs(v - 0.62), 0.06);
  col += uB * led * (0.3 + 2.4 * uHat);

  // Studs sit on every second rib
  float grid = 0.62;
  float rr = floor(y * 0.5);
  vec2 s = vec2(fract(x / grid + 0.5 * mod(rr, 2.0)) - 0.5, fract(y * 0.5) - 0.5);
  s *= vec2(grid * zoom, 2.0) * vec2(0.5, 0.5);
  float open = 0.34 * uKick * step(0.35, hash(vec2(floor(x / grid + 0.5 * mod(rr, 2.0)), rr + floor(uBeat))));
  float sideX = s.x < 0.0 ? -1.0 : 1.0;
  vec2 d2 = vec2(abs(s.x) - open, abs(s.y));
  float d = d2.x * 1.35 + d2.y - 0.40;
  float inside = smoothstep(px * 0.6, -px * 0.6, d) * step(0.0, d2.x);
  float facet = s.y > 0.0 ? (sideX > 0.0 ? 0.20 : 0.42) : (sideX > 0.0 ? 0.03 : 0.10);
  vec3 stud = mix(steel, uC, 0.3) * facet * (0.55 + 0.6 * (d2.y * 1.5));
  float gap = smoothstep(open + 0.02, open - 0.02, abs(s.x)) * smoothstep(0.42, 0.30, d2.y + abs(s.x));
  col = mix(col, col * 0.25, smoothstep(0.22, 0.0, d) * 0.75);
  col = mix(col, stud, inside);
  col += mix(uA, uC, 0.5) * gap * step(0.02, open) * 2.4;

  float vig = exp(-dot(p, p) * 0.22);
  return uBg + col * vig;
}
