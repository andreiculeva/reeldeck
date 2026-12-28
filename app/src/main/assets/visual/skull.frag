// A real skull shape under club lights. bone.frag has already drawn it into uSkull, square,
// with the background left empty; this places it: one, a crowd, a ring or an endless zoom.
uniform sampler2D uSkull;

vec4 look(vec2 p) {
  vec2 u = p / 3.03 + 0.5;
  vec4 s = texture(uSkull, u);
  s *= step(abs(p.x), 1.51) * step(abs(p.y), 1.51);
  s.rgb = s.a > 0.004 ? s.rgb / s.a : vec3(0.0);
  return vec4(s.rgb * s.rgb * 4.0, s.a);
}
vec3 over(vec3 back, vec4 s) { return mix(back, s.rgb, s.a); }

vec3 scene(vec2 p) {
  float r = length(p), a = atan(p.y, p.x);
  // Smoke with light cutting through it from behind
  float smoke = fbm(p * 1.6 + vec2(0.05 * uTravel, -0.08 * uTravel));
  float rays = 0.0;
  for (int i = 0; i < 2; i++) {
    float t = a * (5.0 + 4.0 * float(i)) + (i == 0 ? 1.0 : -1.0) * uTravel * 0.10 + uSeed.x * 20.0;
    rays += pow(0.5 + 0.5 * sin(t + 1.5 * sin(a * 2.0 - uTravel * 0.07 + float(i))), 6.0);
  }
  vec3 col = uBg * 0.6 + mix(uB, uA, smoothstep(0.2, 0.8, smoke)) * smoke * smoke * (0.10 + 0.9 * rays * exp(-r * 0.75) * (0.35 + 1.1 * uKick));
  col += uA * exp(-r * r * 2.2) * 0.35 * uKick;

  float k = uSeed.y;
  if (k < 0.42) {
    // One skull, huge, leaving coloured echoes behind
    float s = mix(0.98, 1.22, uSeed.z);
    vec2 q = p / s - vec2(0.0, 0.02);
    for (int i = 5; i > 0; i--) {
      float f = float(i);
      vec4 e = look(q / (1.0 + f * (0.10 + 0.16 * uKick)));
      vec3 ink = (i & 1) == 1 ? uA : uB;
      float l = dot(e.rgb, vec3(0.33));
      col = mix(col, ink * (0.05 + 1.1 * l), e.a * (0.75 - 0.10 * f));
    }
    col = over(col, look(q));
  } else if (k < 0.62) {
    // Rows of heads sliding past each other, every other one facing away
    float n = 1.45 + 0.75 * uSeed.z;
    vec2 g = p * n; float row = floor(g.y / 2.7 + 0.5), way = mod(row, 2.0) * 2.0 - 1.0;
    g.x += way * (stepBeat(2.0) * 0.86 + 0.15 * uTravel) + (way + 1.0) * 0.43;
    float id = floor(g.x / 1.72 + 0.5);
    vec2 q = vec2(g.x - id * 1.72, g.y - row * 2.7 - 0.12);
    if (mod(id + row, 2.0) > 0.5) q.x = -q.x;
    vec4 s = look(q);
    vec3 gel = mod(id + row, 3.0) < 1.0 ? uA : mod(id + row, 3.0) < 2.0 ? uB : vec3(1.0);
    col = over(col * 0.5, vec4(s.rgb * mix(vec3(1.0), gel * 1.5, 0.45 + 0.4 * uHat), s.a));
  } else if (k < 0.80) {
    // Heads rushing out of the middle, one after another
    float z = uTravel * 0.22, f0 = fract(z), n0 = floor(z);
    for (int i = 0; i < 6; i++) {
      float age = float(5 - i) + f0, s = 0.035 * pow(2.15, age), id = n0 - float(5 - i);
      float h = hash(vec2(id, 3.0));
      vec2 q = rot((h - 0.5) * 1.2) * (p - (vec2(h, hash(vec2(id, 5.0))) - 0.5) * 0.22 * s) / s;
      if (h > 0.5) q.x = -q.x;
      vec4 e = look(q);
      vec3 gel = mod(id, 3.0) < 1.0 ? vec3(1.0) : mod(id, 3.0) < 2.0 ? uA * 1.5 : uB * 1.5;
      col = mix(col * (1.0 - 0.45 * e.a), e.rgb * mix(vec3(1.0), gel, 0.7) * (0.35 + 0.65 * smoothstep(0.0, 0.3, s)), e.a * smoothstep(0.0, 0.8, age));
    }
  } else {
    // A ring of heads turning around a big one
    float n = uSeed.z < 0.5 ? 6.0 : 8.0, s = 2.0 * PI / n;
    float t = a + 0.22 * uTravel, id = floor(t / s + 0.5);
    float at = id * s - 0.22 * uTravel;
    vec2 c = vec2(cos(at), sin(at)) * (1.08 + 0.16 * uKick);
    vec4 e = look(rot(at - PI * 0.5) * (p - c) / 0.36);
    col = over(col, vec4(e.rgb * (mod(id, 2.0) < 0.5 ? uA : uB) * 1.6, e.a));
    col = over(col, look(p / 0.72));
  }
  return col;
}
