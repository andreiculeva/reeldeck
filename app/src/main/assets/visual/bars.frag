// Two hard-edged gratings multiplied together. Every beat shifts one of them.
float grate(float x) { return clamp(sin(x) / (fwidth(x) * 0.75 + 1e-4), -1.0, 1.0); }

vec3 scene(vec2 p) {
  float b = floor(uBeat), e = glide(fract(uBeat));
  float ang = (uSeed.x - 0.5) * PI;
  if (uSeed.y < 0.5) ang += stepBeat(2.0) * PI * 0.25 * (uSeed.z < 0.5 ? 1.0 : -1.0);
  vec2 q = rot(ang) * p;

  float f1 = 5.0 + floor(uSeed.z * 5.0) * 3.0;
  float warp = 0.0;
  if (uSeed.w > 0.5) warp = 0.22 * sin(q.y * 3.0 + uBeat * PI * 0.5) * (0.4 + uBass);
  float s1 = grate((q.x + warp) * f1 + uTravel * 2.2);

  float s2;
  float kind = fract(uSeed.w * 7.31 + uSeed.z);
  vec2 c = 0.5 * mix(vec2(sin(b * 2.1 - 2.1), cos(b * 1.3 - 1.3)), vec2(sin(b * 2.1), cos(b * 1.3)), e) * step(0.5, uSeed.x);
  float r = length(p - c);
  if (kind < 0.40) s2 = grate(r * (9.0 + 5.0 * uSeed.x) - uTravel * 4.0);
  else if (kind < 0.65) { float k = 0.42 + 0.30 * uKick + 0.18 * uBass; s2 = clamp((r - k) / fwidth(r), -1.0, 1.0); }
  else if (kind < 0.85) s2 = grate((rot(0.10 + 0.35 * uKick) * q).x * f1 * 1.06);
  else s2 = grate(atan(p.y - c.y, p.x - c.x) * floor(6.0 + 6.0 * uSeed.z) + uTravel);

  float m = 0.5 - 0.5 * s1 * s2;
  // Keep the lit share near half and pull large bright areas down a little
  vec3 lit = mix(uA, uC, 0.15) * (0.62 + 0.5 * uKick);
  vec3 col = mix(uBg, lit, m);
  float seam = 1.0 - abs(s2);
  col += uB * seam * step(kind, 0.65) * step(0.40, kind) * 1.5;
  return col;
}
