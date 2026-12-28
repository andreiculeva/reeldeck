// A field of lamps. Kicks send rings through it, hats make it sparkle.
float field(vec2 c, float t) {
  float n = noise(c * 1.1 + vec2(t * 0.6, -t * 0.4)) * 0.6 + noise(c * 2.7 - vec2(t * 0.9, 0.0)) * 0.4;
  float ring = 0.0;
  for (int i = 0; i < 3; i++) {
    float age = fract(uBeat) + float(i);
    float d = length(c) - age * 1.15;
    ring += exp(-d * d * 26.0) * exp(-age * 0.75) * smoothstep(0.0, 0.3, age);
  }
  return smoothstep(0.42 - 0.18 * uEnergy, 0.95, n) * (0.55 + 0.6 * uBass) + ring * (0.5 + 0.7 * uEnergy);
}

vec3 lamps(vec2 g, float cells, float t, float fade) {
  vec2 q = g * cells;
  vec2 id = floor(q), f = fract(q) - 0.5;
  vec2 c = (id + 0.5) / cells;
  float v = field(c, t);
  float h = hash(id + 40.0);
  float spark = step(0.965 - 0.03 * uHat, hash(id + floor(uBeat * 4.0) * 7.0)) * uHat;
  float size = 0.05 + 0.40 * clamp(v, 0.0, 1.0);
  float aa = clamp(fwidth(q.x) + fwidth(q.y), 0.02, 0.9);
  float d = uSeed.z < 0.6 ? length(f) : max(abs(f.x), abs(f.y));
  float m = smoothstep(size + aa * 0.5, size - aa * 0.5, d);
  vec3 col = mix(uA, uB, smoothstep(0.35, 0.75, noise(c * 0.8 + 9.0 * uSeed.xy + t * 0.1)));
  col = mix(col, uC, clamp(v - 0.75, 0.0, 1.0) + spark);
  return col * m * (0.10 + 1.5 * v + 2.5 * spark) * fade;
}

vec3 scene(vec2 p) {
  float t = uTravel * 0.5 + uSeed.w * 40.0;
  vec3 col;
  if (uSeed.x < 0.45) {
    p = rot((uSeed.y - 0.5) * 0.9) * p * (1.0 + 0.12 * sin(uBeat * PI / 16.0));
    col = lamps(p, 13.0 + floor(uSeed.y * 12.0), t, 1.0);
  } else if (uSeed.x < 0.8) {
    // Floor and ceiling meeting at the horizon
    float roll = (uSeed.y - 0.5) * 0.7;
    vec2 q = rot(roll) * p;
    float d = abs(q.y) + 0.06;
    float z = 0.9 / d;
    vec2 g = vec2(q.x * z, z + uTravel * 0.8);
    float fade = exp(-z * 0.16) * smoothstep(0.02, 0.2, abs(q.y));
    float wave = 0.5 + 0.5 * sin(z * 1.5 - uBeat * PI);
    vec2 cg = g * 3.0;
    vec2 id = floor(cg), f = fract(cg) - 0.5;
    float h = noise(id * 0.28 + 4.0) * 0.8 + 0.7 * wave * uKick;
    float aa = clamp(fwidth(cg.y), 0.03, 0.9);
    float size = 0.07 + 0.34 * h;
    float m = smoothstep(size + aa, size - aa, length(f)) * (1.0 - 0.6 * aa);
    float sp = step(0.93, hash(id + floor(uBeat * 4.0))) * uHat;
    col = mix(q.y > 0.0 ? uA : uB, uC, sp) * m * (0.3 + 1.7 * h + 2.0 * sp) * fade * 1.6;
    col += uA * exp(-abs(q.y) * 26.0) * (0.10 + 0.5 * uKick);
  } else {
    // Polar grid
    float r = length(p);
    float a = atan(p.y, p.x) / (2.0 * PI) + 0.02 * uTravel;
    float rings = 9.0;
    float ri = floor(r * rings);
    float count = max(6.0, floor(ri * 6.2832));
    vec2 q = vec2(a * count, r * rings);
    vec2 id = vec2(mod(floor(q.x), count), ri), f = fract(q) - 0.5;
    float v = exp(-pow(r - fract(uBeat) * 1.7, 2.0) * 18.0) * pulse(fract(uBeat), 1.0);
    float want = 0.22 + 0.3 * uMid;
    v += mix(step(hash(id + floor(uBeat) - 1.0), want), step(hash(id + floor(uBeat)), want), glide(fract(uBeat))) * 0.55;
    float size = 0.08 + 0.36 * clamp(v, 0.0, 1.0);
    float aa = rings * 2.0 / min(uRes.x, uRes.y) * 1.5;
    float m = smoothstep(size + aa, size - aa, length(f));
    col = mix(mix(uA, uB, hash(id + 3.0)), uC, clamp(v - 0.7, 0.0, 1.0)) * m * (0.12 + 1.8 * v);
  }
  return uBg + col;
}
