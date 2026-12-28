// Hard-edged line geometry that changes shape on the beat.
float px;

float shape(vec2 p, float kind, float r) {
  if (kind < 1.0) return length(p) - r;
  if (kind < 2.0) { vec2 d = abs(p); return max(d.x, d.y) - r * 0.88; }
  if (kind < 3.0) { vec2 d = abs(p); return (d.x + d.y) * 0.7071 - r * 0.78; }
  float a = atan(p.x, p.y), s = PI / 3.0;
  a = mod(a + s, 2.0 * s) - s;
  return length(p) * cos(a) - r * 0.62;
}
float ink(float d, float w) { return smoothstep(w + px, w - px, abs(d)); }
float fill(float d) { return smoothstep(px, -px, d); }

vec3 nested(vec2 p) {
  vec3 col = vec3(0.0);
  float b = floor(uBeat), e = glide(fract(uBeat));
  // The two halves slide apart along one axis and snap back
  float ax = hash(vec2(floor(uBeat / 2.0), uSeed.x * 97.0)) < 0.5 ? 0.0 : PI * 0.5;
  vec2 q = rot(ax) * p;
  float slide = step(0.5, hash(vec2(b, uSeed.y * 31.0))) * pulse(fract(uBeat), 2.5) * 0.5;
  q.y += sign(q.x) * slide;
  q = rot(-ax) * q;
  for (int i = 0; i < 6; i++) {
    float fi = float(i);
    float id = hash(vec2(fi, uSeed.z * 61.0));
    float k0 = floor(4.0 * hash(vec2(fi + b - 1.0, uSeed.w * 41.0)));
    float k1 = floor(4.0 * hash(vec2(fi + b, uSeed.w * 41.0)));
    float r = 0.16 + 0.165 * fi + uKick * 0.05 * (fi + 1.0) * 0.5 + 0.02 * uBass;
    float turn = PI * 0.25 * stepBeat(id < 0.5 ? 2.0 : 4.0) * (id < 0.25 ? -1.0 : 1.0) * step(0.3, id);
    vec2 s = rot(turn) * q;
    float d = mix(shape(s, k0, r), shape(s, k1, r), e);
    vec3 c = id < 0.45 ? uA : id < 0.75 ? uB : uC;
    float w = id > 0.6 ? 0.026 : 0.007;
    float v = ink(d, w);
    if (id < 0.33) {
      // Hatched band
      float band = smoothstep(0.045 + px, 0.045 - px, abs(d));
      float h = 0.5 + 0.5 * sin((s.x + s.y) * 130.0 + uTravel * 9.0);
      v = band * smoothstep(0.35, 0.65, h) * 0.8;
    }
    float need = 0.12 + 0.25 * (1.0 - uEnergy);
    float on = mix(step(need, hash(vec2(fi * 3.0 + b - 1.0, uSeed.x * 13.0))), step(need, hash(vec2(fi * 3.0 + b, uSeed.x * 13.0))), e);
    col += c * v * on * (1.1 + 1.6 * uKick);
  }
  return col;
}

vec3 rings(vec2 p) {
  vec3 col = vec3(0.0);
  float f = fract(uBeat);
  float n = 2.0 + floor(uSeed.y * 3.0);
  for (int i = 0; i < 7; i++) {
    float age = f + float(i);
    float grow = smoothstep(0.0, 0.3, age);
    float born = floor(uBeat) - float(i);
    float k = floor(4.0 * hash(vec2(floor(born / n), uSeed.x * 53.0)));
    float r = 0.05 + 0.31 * pow(age, 1.12);
    vec2 q = rot(born * PI * 0.125 * step(0.5, uSeed.z) + age * 0.08) * p;
    float w = 0.055 * exp(-age * 0.55) + 0.003;
    float v = ink(shape(q, k, r), w) * exp(-age * 0.28) * grow;
    col += (mod(born, 4.0) < 1.0 ? uC : mod(born, 2.0) < 1.0 ? uB : uA) * v * 1.9;
  }
  float core = fill(shape(rot(stepBeat(1.0) * PI * 0.25) * p, 1.0, 0.045 + 0.09 * uKick));
  return col + uC * core * 1.5;
}

vec3 sliced(vec2 p) {
  float b = floor(uBeat);
  float rows = 5.0 + floor(uSeed.y * 6.0);
  vec2 q = rot((uSeed.z - 0.5) * 1.2) * p;
  float row = floor(q.y * rows * 0.5);
  float push = (hash(vec2(row, b)) - 0.5) * 1.5;
  q.x += push * pulse(fract(uBeat), 3.5) * step(0.35, hash(vec2(row, b + 9.0)));
  float bar = floor(uBeat / 4.0), turn = smoothstep(0.0, 1.0, mod(uBeat, 4.0));
  float k0 = floor(4.0 * hash(vec2(bar - 1.0, uSeed.x * 71.0))), k = floor(4.0 * hash(vec2(bar, uSeed.x * 71.0)));
  float r = 0.62 + 0.10 * uKick;
  float d = mix(shape(q, k0, r), shape(q, k, r), turn);
  float gap = smoothstep(0.0, px * rows, abs(fract(q.y * rows * 0.5) - 0.5) * -1.0 + 0.47);
  vec3 col = uA * fill(d) * gap * (0.75 + 0.9 * uKick);
  vec2 hq = rot(PI * 0.25 * stepBeat(2.0)) * q;
  float hr = 0.34 + 0.05 * uBass;
  float hole = mix(shape(hq, mod(k0 + 1.0, 4.0), hr), shape(hq, mod(k + 1.0, 4.0), hr), turn);
  col *= smoothstep(-px, px, hole);
  col += uC * ink(hole, 0.006) * 1.6;
  col += uB * ink(shape(p, k, 0.9 + 0.18 * fract(uBeat)), 0.004) * pulse(fract(uBeat), 2.0) * 2.0;
  return col;
}

vec3 tiles(vec2 p) {
  float n = 1.5 + floor(uSeed.y * 2.0);
  vec2 g = p * n + 0.5 * step(0.5, uSeed.z);
  vec2 id = floor(g), q = (fract(g) - 0.5) * 2.0;
  px *= n * 2.0;
  float h = hash(id + floor(uSeed.x * 90.0));
  float b = stepBeat(h < 0.5 ? 1.0 : 2.0) + h * 4.0;
  float bar = floor(uBeat / 4.0), turn = smoothstep(0.0, 1.0, mod(uBeat, 4.0) - 0.5 * h);
  float k0 = floor(4.0 * hash(id + vec2(bar - 1.0, 3.0))), k = floor(4.0 * hash(id + vec2(bar, 3.0)));
  float wave = pulse(fract(uBeat - length(id) * 0.16), 3.0);
  vec2 sq = rot(b * PI * 0.25) * q;
  float d = mix(shape(sq, k0, 0.56 + 0.22 * wave), shape(sq, k, 0.56 + 0.22 * wave), turn);
  float half_ = floor(uBeat / 2.0);
  float solid = mix(step(hash(id + vec2(5.0, half_ - 1.0)), 0.34), step(hash(id + vec2(5.0, half_)), 0.34), smoothstep(0.0, 0.7, mod(uBeat, 2.0)));
  vec3 c = h < 0.55 ? uA : h < 0.85 ? uB : uC;
  float v = mix(ink(d, 0.02) * 1.5, fill(d) * 0.9, solid);
  float inner = ink(shape(rot(-b * PI * 0.25) * q, k, 0.28), 0.014);
  return c * v * (0.35 + 1.4 * wave) + uC * inner * wave;
}

vec3 scene(vec2 p) {
  px = 2.0 / min(uRes.x, uRes.y);
  float v = uSeed.x * 4.0;
  vec3 c = v < 1.3 ? nested(p) : v < 2.3 ? rings(p) : v < 3.2 ? sliced(p) : tiles(p);
  return uBg + c;
}
