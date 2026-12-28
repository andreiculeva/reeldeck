// Looking down a spiral staircase that never ends.
vec3 scene(vec2 p) {
  p += (uSeed.yz - 0.5) * 0.35;
  float r = length(p) + 1e-4, a = atan(p.y, p.x) / (2.0 * PI);
  float dir = uSeed.x < 0.5 ? 1.0 : -1.0, steps = 14.0 + floor(uSeed.w * 8.0);
  float turn = log(r) * -0.62, spin = uTravel * 0.045 * dir;
  float s = a * dir + spin;
  float lap = turn + s, flight = floor(lap), inX = fract(lap);          // position across the stair
  float st = (s - floor(lap) * 0.0) * steps - 0.0, k = fract(st), id = floor(st) + flight * steps * 0.0;
  float depth = clamp(-turn * 0.42, 0.0, 1.0);
  float px = fwidth(log(r)) * 0.62 + 1e-4, pk = fwidth(st);
  if (pk > 0.5) pk = 0.02;
  float tread = 0.16 + 0.62 * k;
  float nose = smoothstep(0.93 - pk, 0.95, k);
  float h = hash(vec2(mod(id, steps), flight));
  float lit = pulse(fract(uBeat - h), 2.0) * step(0.55, h);
  vec3 col = mix(uA, uB, step(0.5, hash(vec2(flight, 3.0))) * 0.8) * tread * (0.55 + 1.7 * lit * uEnergy);
  col += mix(uA, uC, 0.6) * nose * 0.45;
  // Well, inner wall and hand rail
  float wall = smoothstep(0.70, 0.70 + px, inX);
  col = mix(col, uA * 0.045 * (1.0 + 2.0 * (1.0 - inX)), wall);
  float post = smoothstep(0.10 + pk, 0.10, abs(fract(st * 1.0) - 0.5)) * smoothstep(0.70, 0.71, inX) * smoothstep(0.86, 0.85, inX);
  col += mix(uB, uC, 0.4) * post * 0.35;
  float rail = smoothstep(0.022 + px, 0.022 - px, abs(inX - 0.87));
  col = mix(col, mix(uB, uC, 0.55) * (0.65 + 0.8 * uKick), rail);
  col *= smoothstep(0.0, 0.08, inX) * 0.35 + 0.65;
  col *= exp(-depth * 2.0) + 0.05;
  col += mix(uA, uC, 0.5) * exp(-r * 9.0) * (0.3 + 1.6 * uKick);
  return uBg + col * 1.35;
}
