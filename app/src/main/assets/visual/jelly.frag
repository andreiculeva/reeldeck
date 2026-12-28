// Jellyfish that pulse with the bass.
vec3 one(vec2 p, float h, float t) {
  float beat = fract(uBeat * 0.5 + h);
  float squeeze = 0.5 + 0.5 * cos(beat * 2.0 * PI);
  float w = mix(0.50, 0.64, squeeze), tall = mix(0.60, 0.46, squeeze);
  vec2 q = p;
  if (abs(q.x) > 1.25 || q.y > 1.2 || q.y < -1.75) return vec3(0.0);   // too far away to light anything
  q.x += 0.05 * sin(q.y * 3.0 + t * 1.3 + h * 6.0) * smoothstep(0.2, -1.2, q.y);
  float rim = -0.05 + 0.03 * cos(q.x / w * 14.0);
  float r = length(vec2(q.x / w, max(q.y, 0.0) / tall));
  float bell = max(r - 1.0, (rim - q.y) * 2.0);
  float in_ = smoothstep(0.02, -0.02, bell);
  float edge = exp(-abs(bell) * 16.0);
  float ribs = pow(0.5 + 0.5 * cos(atan(q.x / w, max(q.y, 0.0) / tall + 0.12) * 17.0), 6.0);
  vec3 c0 = h < 0.55 ? uA : uB, c1 = h < 0.55 ? uB : uA;
  vec3 col = c0 * in_ * (0.08 + 0.30 * r * r * r + 0.28 * ribs * r) + mix(c0, uC, 0.4) * edge * (0.4 + 0.5 * uBass);
  float core = exp(-dot(q - vec2(0, 0.16), q - vec2(0, 0.16)) * 26.0);
  col += mix(c1, uC, 0.3) * core * (0.5 + 1.2 * uKick) * in_;
  // Tentacles trail behind the bell
  if (q.y < 0.08) {
    float down = -q.y;
    for (int i = 0; i < 7; i++) {
      float f = (float(i) - 3.0) / 3.0;
      float x = f * w * 0.82 * (1.0 - 0.25 * down) + 0.11 * sin(down * 5.0 - t * 2.2 + f * 2.0 + h * 9.0) * (0.3 + down) ;
      float d = abs(q.x - x);
      float len = 1.15 + 0.35 * hash(vec2(float(i), h * 50.0));
      float fade = smoothstep(len, 0.0, down);
      float thick = i == 3 || i == 2 || i == 4 ? 0.020 : 0.006;
      col += mix(c0, uC, 0.25) * exp(-max(0.0, d - thick) * 90.0) * fade * (0.35 + 0.35 * sin(down * 26.0 - t * 5.0)) ;
    }
  }
  return col;
}

vec3 scene(vec2 p) {
  float t = uTravel * 0.7;
  vec3 col = mix(uB, uA, 0.3) * 0.05 * (p.y + 1.2) + uB * 0.10 * pow(fbm(p * 1.2 + vec2(0.0, -t * 0.08)), 2.0);
  // Drifting specks
  for (int k = 0; k < 2; k++) {
    vec2 g = p * (6.0 + 5.0 * float(k)) + vec2(t * 0.2, -t * 0.5 * float(k + 1));
    vec2 id = floor(g), f = fract(g) - 0.5;
    f += (vec2(hash(id), hash(id + 40.0)) - 0.5) * 0.7;
    col += uC * smoothstep(0.06, 0.0, length(f)) * step(0.7, hash(id + 9.0)) * 0.35;
  }
  int n = uSeed.x < 0.4 ? 1 : 9;
  for (int i = 0; i < n; i++) {
    float h = hash(vec2(float(i), floor(uSeed.y * 99.0)));
    float s = n == 1 ? 0.85 : mix(1.0, 2.6, float(8 - i) / 8.0);
    vec2 c = n == 1 ? vec2(0.0, 0.30) : vec2((hash(vec2(h, 3.0) * 99.0) - 0.5) * 3.2, 0.0);
    float rise = n == 1 ? 0.05 * sin(uBeat * PI) : mod(uBeat * 0.05 + h * 3.0, 3.6) - 1.8;
    vec2 q = rot((h - 0.5) * 0.9 + 0.1 * sin(t * 0.3 + h * 6.0)) * (p - c - vec2(0.0, rise)) * s;
    col += one(q, h, t) * (n == 1 ? 1.25 : 1.4 / sqrt(s));
  }
  return uBg + col;
}
