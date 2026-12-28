// A corridor of light strips with a wet floor.
vec3 strips(vec2 w, float z, float wall, float blur) {
  // w.x runs across the wall, z along the corridor
  float id = floor(z), f = fract(z) - 0.5;
  float aa = fwidth(z) * 0.8 + 1e-3 + blur;
  float seq = mod(id, 4.0);
  // A pulse of light runs down the corridor, one strip every half beat
  float age = mod(uBeat * 2.0 - seq, 4.0);
  float on = 0.16 + 0.84 * smoothstep(0.0, 0.7, age) * exp(-age * 0.9) * 1.5;
  float off = step(0.14, hash(vec2(id, wall * 7.0)));
  float w0 = 0.055;
  float s = smoothstep(w0 + aa, w0 - aa, abs(f)) / (1.0 + 7.0 * blur);
  vec3 c = seq < 1.0 ? uB : uA;
  c = mix(c, uC, 0.35 * on);
  return c * s * (0.25 + 1.5 * on * (0.5 + uKick)) * mix(0.25, 1.0, off);
}

vec3 scene(vec2 p) {
  float roll = (uSeed.x - 0.5) * 0.8 + (uSeed.y < 0.35 ? uBeat * PI / 32.0 : 0.0);
  p = rot(roll) * p;
  p += 0.12 * vec2(sin(uBeat * PI / 16.0), 0.6 * cos(uBeat * PI / 12.0));
  vec3 rd = vec3(p, 1.25 - 0.45 * uBuild);
  vec2 size = uSeed.z < 0.5 ? vec2(1.35, 0.95) : vec2(1.0, 1.0);
  vec2 k = size / (abs(rd.xy) + 1e-4);
  bool onSide = k.x < k.y;
  float t = min(k.x, k.y);
  vec3 q = rd * t;
  float cam = uTravel * 1.7;
  float z = q.z * 0.62 + cam;
  float fog = exp(-q.z * 0.13);
  vec3 col;
  float across = onSide ? q.y / size.y : q.x / size.x;
  float wall = onSide ? (q.x > 0.0 ? 0.0 : 1.0) : (q.y > 0.0 ? 2.0 : 3.0);

  if (wall == 3.0) {
    // Floor: blurred mirror of the ceiling and walls, broken by ripples
    float rough = 0.09 + 0.10 * noise(vec2(q.x * 7.0, z * 5.0));
    vec3 up = strips(vec2(across, 0.0), z + 0.05 * (noise(vec2(q.x * 16.0, z * 11.0)) - 0.5), 2.0, rough);
    float edge = exp(-(1.0 - abs(across)) * 4.0);
    col = up * (0.55 + 0.8 * edge) + uA * 0.02;
  } else {
    col = strips(vec2(across, 0.0), z, wall, 0.0);
    // Panels between the strips
    vec2 g = vec2(across * 3.0, z * 4.0);
    float seam = min(abs(fract(g.x) - 0.5), abs(fract(g.y) - 0.5));
    col += uA * 0.018 * (0.5 + hash(floor(g))) * step(0.03, seam);
    float win = smoothstep(0.55, 0.95, sin(uBeat * PI * 0.25 + 6.2832 * hash(floor(g)))) * step(0.4, hash(floor(g) + 9.0));
    col += uB * win * step(0.10, seam) * 0.22 * (0.3 + uHigh);
    float glow = exp(-abs(fract(z) - 0.5) * 6.0);
    col += uA * glow * 0.08 * (0.4 + uKick);
  }
  // Rails where the walls meet
  float px = 2.0 / min(uRes.x, uRes.y);
  float corner = abs(k.x - k.y) / (t * t) ;
  float rail = smoothstep(0.012 + px, 0.012 - px, corner);
  col += mix(uB, uC, 0.3) * rail * (0.5 + 1.2 * uBass);

  col *= fog;
  float d = length(p);
  col += mix(uA, uC, 0.4) * exp(-d * 11.0) * (0.4 + 2.2 * uKick);
  return uBg + col * 1.5;
}
