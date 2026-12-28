// Northern lights over a dark ridge.
vec3 scene(vec2 p) {
  float t = uTravel * 0.16, px = pix();
  vec3 col = mix(uBg, uB * 0.10, smoothstep(1.2, -0.6, p.y));
  vec2 g = p * 9.0 + 40.0, id = floor(g), f = fract(g) - 0.5 - (vec2(hash(id), hash(id + 9.0)) - 0.5) * 0.8;
  col += uC * exp(-dot(f, f) * 900.0) * step(0.72, hash(id + 3.0)) * (0.5 + uHat);
  for (int k = 0; k < 4; k++) {
    float fk = float(k), x = p.x * (0.75 + 0.18 * fk) + fk * 3.7 + uSeed.x * 30.0;
    float base = -0.18 + 0.20 * fk * 0.6 + 0.34 * (noise(vec2(x * 0.9, t + fk)) - 0.5) + 0.10 * sin(x * 2.3 + t * 2.0);
    float y = p.y - base;
    float fold = noise(vec2(x * 5.0 + 1.6 * noise(vec2(x * 1.4, t * 1.5)), t * 2.0 + fk * 5.0));
    float rays = 0.45 + 0.75 * noise(vec2(x * 22.0 + 4.0 * fold, t * 3.0)) + 0.35 * uHigh * noise(vec2(x * 60.0, uBeat));
    float tall = 0.20 + 0.42 * fold + 0.18 * uBass;
    float curtain = smoothstep(-0.035, 0.03, y) * exp(-max(0.0, y) / tall * 2.1);
    float run = 0.7 + 0.9 * pulse(fract(uBeat * 0.5 - x * 0.12 + fk * 0.25), 1.5) * uEnergy;
    vec3 c = mix(mix(uA, uC, 0.25), uB, smoothstep(0.0, 0.9, y / tall));
    col += c * curtain * rays * fold * 1.0 * run + uC * exp(-abs(y) * 40.0) * fold * 0.30 * run;
  }
  // Ridge and its reflection line
  float h = -0.62 + 0.20 * fbm(vec2(p.x * 1.3 + uSeed.y * 20.0, 2.0)) + 0.05 * noise(vec2(p.x * 9.0, 4.0));
  float land = smoothstep(px, -px, p.y - h);
  col = mix(col, uBg * 0.6 + uA * 0.012, land);
  col += uA * smoothstep(0.02, 0.0, abs(p.y - h)) * 0.10;
  return uBg + col * 1.3;
}
