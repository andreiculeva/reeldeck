// An eye that blinks with the bars; the pupil breathes with the bass.
float ringNoise(float a, float count, float r) {
  // Noise that wraps cleanly around the circle
  float x = (a / (2.0 * PI) + 0.5) * count;
  float i = floor(x), f = x - i;
  f = f * f * (3.0 - 2.0 * f);
  float n0 = noise(vec2(mod(i, count) * 3.7, r)), n1 = noise(vec2(mod(i + 1.0, count) * 3.7, r));
  return mix(n0, n1, f);
}

vec3 eye(vec2 p, float open, float seed, float slit) {
  float px = fwidth(p.x);
  vec2 q = p;
  // Lids
  float lx = clamp(1.0 - (q.x * q.x) / 2.1, 0.0, 1.0);
  float up = 0.80 * pow(lx, 0.8) * open, dn = -0.66 * pow(lx, 0.9) * open;
  float lid = min(up - q.y, q.y - dn);

  float gaze = stepBeat(4.0);
  vec2 look = 0.16 * vec2(sin(gaze * 2.4 + seed * 9.0), 0.5 * cos(gaze * 1.7 + seed * 5.0));
  q -= look;
  float r = length(q), a = atan(q.y, q.x);
  float R = 0.64;
  float pr = 0.17 + 0.13 * (1.0 - uBass) + 0.05 * uKick;
  float pupil = length(q / vec2(mix(1.0, 0.34, slit), mix(1.0, 1.65, slit))) - pr;

  float k = (r - pr) / (R - pr);
  float wob = r * 5.0 - uTravel * 0.25;
  float fib = ringNoise(a + 0.10 * sin(r * 14.0), 96.0, r * 3.0 + seed * 50.0);
  float fine = ringNoise(a, 230.0, wob);
  float crypt = ringNoise(a, 17.0, r * 9.0 + seed * 20.0);
  float body = 0.25 + 0.95 * pow(fib, 1.6) + 0.35 * (fine - 0.5);
  body *= 0.6 + 0.8 * smoothstep(0.25, 0.7, crypt);
  body *= smoothstep(1.02, 0.72, r / R);                // dark outer ring
  body += 0.85 * exp(-abs(k - 0.16) * 11.0) * (0.5 + fib); // bright collar around the pupil
  float pulse = exp(-pow((k - fract(uBeat) * 1.25) * 6.0, 2.0)) * pulse(fract(uBeat), 1.5);
  vec3 col = mix(uA, uC, clamp(0.25 + 0.55 * exp(-k * 3.0), 0.0, 1.0)) * body * 0.85;
  col += mix(uB, uC, 0.3) * pulse * (0.4 + fib) * (0.5 + uKick);
  col *= smoothstep(-0.012, 0.03, pupil);

  // The white, kept dim
  vec3 white = mix(uA, uC, 0.75) * (0.12 + 0.05 * noise(p * 9.0)) * (0.5 + 0.5 * lx);
  float in_ = smoothstep(R + 0.02, R - 0.02, r);
  col = mix(white, col, in_);
  // Window reflection
  vec2 g = p - vec2(-0.20, 0.27);
  col += uC * smoothstep(0.012, 0.0, max(abs(g.x + g.y * 0.2) - 0.075, abs(g.y) - 0.09)) * 0.85 * step(0.006, abs(g.x)) * step(0.006, abs(g.y - 0.01));
  // Shade under the upper lid
  col *= 0.35 + 0.65 * smoothstep(0.0, 0.42, lid);

  // Skin: contour lines that echo the lid shape
  float outer = max(q.y + look.y - up, dn - q.y - look.y);
  float lines = 0.5 + 0.5 * sin(outer * 58.0 - uTravel * 1.5);
  vec3 skin = mix(uA, uC, 0.35) * (0.035 + 0.11 * pow(lines, 5.0)) * exp(-outer * 2.4);
  float edge = smoothstep(-px, px, lid);
  col = mix(skin, col, edge);
  col += uA * exp(-abs(lid) * 70.0) * (0.10 + 0.5 * uKick);
  return col;
}

vec3 scene(vec2 p) {
  float cutIn = smoothstep(0.0, 2.5, uT + 0.6);
  if (uSeed.x < 0.62) {
    float bl = mod(uBeat, 8.0);
    float blink = exp(-pow((bl - 7.72) * 5.0, 2.0));
    float open = cutIn * (1.0 - blink) * (0.86 + 0.14 * uEnergy);
    p *= mix(0.62, 0.92, uSeed.y);
    return uBg + eye(p, open, uSeed.z, step(0.45, uSeed.w)) * 1.1;
  }
  // A wall of eyes
  float n = 1.15 + floor(uSeed.y * 2.0) * 0.55;
  vec2 g = p * n / vec2(1.55, 1.0);
  float row = floor(g.y + 0.5);
  g.x += 0.5 * mod(row, 2.0) + 0.05 * uTravel * (mod(row, 2.0) * 2.0 - 1.0);
  vec2 id = floor(g + 0.5);
  vec2 q = (g - id) * vec2(1.55, 1.0) * 1.75;
  float h = hash(id + 77.0);
  float bl = mod(uBeat + h * 8.0, 4.0);
  float open = cutIn * (1.0 - exp(-pow((bl - 3.6) * 4.5, 2.0))) * step(0.12, hash(id + 5.0));
  return uBg + eye(q, open, h, step(0.5, uSeed.w)) * 0.95;
}
