// Molten chrome. The surface is a folded sine field, lit by a banded studio.
vec2 fold(vec2 q, float t) {
  for (float i = 1.0; i < 6.0; i++) {
    q.x += (0.62 + 0.16 * uBass) / i * sin(i * 1.55 * q.y + t + uSeed.x * 6.0);
    q.y += 0.58 / i * cos(i * 1.45 * q.x + t * 0.83 + uSeed.y * 6.0);
  }
  return q;
}
float height(vec2 p, float t) { vec2 q = fold(p, t); return sin(q.x * 1.3 + q.y) * 0.5 + 0.5 * sin(q.y * 1.7 - 0.6); }

vec3 scene(vec2 p) {
  float t = uTravel * 0.42 + uSeed.z * 50.0;
  vec2 s = rot(uSeed.w * 6.28) * p * mix(0.75, 1.35, uSeed.y);
  float e = max(0.006, 3.0 / min(uRes.x, uRes.y));
  float h = height(s, t);
  vec2 g = vec2(height(s + vec2(e, 0), t) - h, height(s + vec2(0, e), t) - h) / e;
  g /= 1.0 + 0.10 * length(g);  // keeps the steepest folds from breaking into dots
  vec3 n = normalize(vec3(-g * 0.50, 1.0));
  vec3 r = reflect(vec3(p * 0.25, -1.0), n);

  // Studio: dark room, two strip lights and a floor bounce
  float up = r.y * 0.5 + 0.5;
  float strip = smoothstep(0.10, 0.0, abs(r.y - 0.42 - 0.15 * sin(uBeat * PI / 8.0)));
  float strip2 = smoothstep(0.06, 0.0, abs(r.x + 0.55)) + 0.6 * smoothstep(0.05, 0.0, abs(r.x - 0.75));
  vec3 col = mix(uBg, uA * 0.50, pow(smoothstep(0.40, 1.0, up), 1.8));
  col += uB * pow(smoothstep(0.55, 0.0, up), 1.8) * 0.30;
  col += mix(uA, uC, 0.75) * strip * (1.1 + 1.3 * uKick);
  col += uB * strip2 * (0.6 + 0.9 * uMid);
  float fres = pow(1.0 - n.z, 2.5);
  col += uA * fres * (0.35 + 0.9 * uBass);
  // Kick ripple
  float d = length(p) - fract(uBeat) * 2.4;
  col *= 1.0 + 1.2 * exp(-d * d * 14.0) * uKick;
  col += uC * pow(max(0.0, dot(n, normalize(vec3(0.35, 0.5, 0.75)))), 60.0) * (0.5 + 1.5 * uHat);
  return col;
}
