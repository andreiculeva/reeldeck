// Balls bouncing in time on a polished floor.
vec4 S[5];
vec3 sky(vec3 r) {
  float h = max(0.0, r.y);
  vec3 c = mix(mix(uA, uC, 0.10) * 0.26, uB * 0.05, smoothstep(0.0, 0.55, h));
  return c + uC * smoothstep(0.985, 0.992, dot(r, normalize(vec3(-0.4, 0.45, -0.8)))) * 1.5;
}
float hitBalls(vec3 ro, vec3 rd, out int which) {
  float best = 1e5; which = -1;
  for (int i = 0; i < 5; i++) { vec3 o = ro - S[i].xyz; float b = dot(o, rd), c = dot(o, o) - S[i].w * S[i].w, h = b * b - c; if (h > 0.0) { float t = -b - sqrt(h); if (t > 0.001 && t < best) { best = t; which = i; } } }
  return best;
}
vec3 floorAt(vec3 q, float t) {
  vec2 g = q.xz * 0.9, w = fwidth(g) + 1e-4;
  vec2 s = clamp((abs(fract(g * 0.5) - 0.5) - 0.25) / w, -0.5, 0.5);
  float chk = 0.5 - 2.0 * s.x * s.y;
  float sh = 1.0;
  for (int i = 0; i < 5; i++) { float d = length(q.xz - S[i].xz - vec2(0.25, 0.1) * S[i].y); sh *= mix(1.0, smoothstep(S[i].w * 0.4, S[i].w * (1.1 + 0.5 * S[i].y), d), 0.85 / (1.0 + S[i].y * 0.7)); }
  float ring = 0.0;
  for (int i = 0; i < 5; i++) { float f = fract(uBeat * (i % 2 == 0 ? 0.5 : 1.0) + (i % 2 == 0 ? 0.0 : 0.0)); ring += exp(-pow((length(q.xz - S[i].xz) - f * 2.2) * 6.0, 2.0)) * exp(-f * 4.0) * smoothstep(0.0, 0.1, f); }
  return (mix(uA * 0.06, mix(uA, uC, 0.75) * 0.75, chk) * sh + uB * ring * 0.8) ;
}
vec3 scene(vec2 p) {
  for (int i = 0; i < 5; i++) {
    float f = float(i), h = hash(vec2(f, floor(uSeed.x * 60.0)));
    float per = i % 2 == 0 ? 0.5 : 1.0, u = fract(uBeat * per), R = 0.42 + 0.26 * h;
    S[i] = vec4((f - 2.0) * 1.15 + 0.4 * (h - 0.5), R + (i % 2 == 0 ? 2.3 : 1.0) * 4.0 * u * (1.0 - u), -0.6 - 1.6 * hash(vec2(f, 9.0 + floor(uSeed.y * 30.0))), R);
  }
  float a = (uSeed.z - 0.5) * 0.9 + 0.12 * sin(uBeat * PI / 16.0);
  vec3 ro = vec3(sin(a) * 3.7, 0.9 + 0.9 * uSeed.w, cos(a) * 3.7 - 1.0), f = normalize(vec3(0, 1.0, -1.2) - ro), r = normalize(cross(f, vec3(0, 1, 0))), u = cross(r, f);
  vec3 rd = normalize(p.x * r + p.y * u + 1.7 * f), col = vec3(0.0), k = vec3(1.0);
  for (int b = 0; b < 3; b++) {
    int w; float t = hitBalls(ro, rd, w), tf = rd.y < 0.0 ? -ro.y / rd.y : 1e5;
    if (w >= 0 && t < tf) {
      vec3 q = ro + rd * t, n = (q - S[w].xyz) / S[w].w; vec3 c = w % 3 == 0 ? uA : w % 3 == 1 ? uB : uC;
      float dif = max(0.0, dot(n, normalize(vec3(-0.4, 0.75, 0.5)))), fr = 0.18 + 0.82 * pow(1.0 - max(0.0, dot(n, -rd)), 4.0);
      float stripe = w % 2 == 0 ? 1.0 : smoothstep(-0.05, 0.05, sin(n.y * 9.0 + uTravel));
      col += k * mix(c * 0.12, c, stripe) * (0.08 + 0.85 * dif) * (1.0 - fr);
      k *= fr * mix(vec3(1.0), c, 0.35); ro = q + n * 0.002; rd = reflect(rd, n);
    } else if (tf < 1e4) {
      vec3 q = ro + rd * tf; float fog = exp(-tf * 0.055), fr = 0.10 + 0.55 * pow(1.0 + rd.y, 5.0);
      col += k * mix(sky(vec3(rd.x, 0.02, rd.z)), floorAt(q, tf), fog) * (1.0 - fr); k *= fr; ro = q + vec3(0, 0.002, 0); rd.y = -rd.y;
    } else { col += k * sky(rd); break; }
  }
  return uBg + col * 1.15;
}
