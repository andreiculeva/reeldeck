// Growing labyrinth stripes, like brain coral.
vec3 scene(vec2 p) {
  p *= mix(0.8, 1.5, uSeed.x);
  float t = uTravel * 0.10;
  vec2 q = p + 0.55 * vec2(noise(p * 1.7 + t), noise(p * 1.7 + 7.0 - t));
  float v = 0.62 * noise(q * 1.6 + uSeed.yz * 30.0) + 0.22 * noise(q * 3.3 + 9.0) + 0.35 * noise(q * 0.8);
  float freq = mix(16.0, 30.0, uSeed.w);
  float s = v * freq - uTravel * 0.7;
  float w = sin(s);
  float h = smoothstep(-0.55, 0.65, w);
  float aa = fwidth(s);
  vec2 g = vec2(dFdx(h), dFdy(h)) / pix();
  vec3 n = normalize(vec3(-g * 0.11, 1.0));
  float dif = max(0.0, dot(n, normalize(vec3(-0.5, 0.7, 0.6))));
  float spec = pow(max(0.0, dot(n, normalize(vec3(-0.3, 0.45, 0.85)))), 40.0);
  vec3 c = mix(uB * 0.35, uA, h);
  c = mix(c, uC, smoothstep(0.62, 0.9, v) * 0.5 * h);
  vec3 col = c * (0.10 + 0.95 * dif) + uC * spec * h * (0.5 + uHat);
  float ring = exp(-pow((length(p) - fract(uBeat) * 2.0) * 3.5, 2.0)) * pulse(fract(uBeat), 1.5);
  col += uA * h * ring * 1.3 * uKick;
  return uBg + col * mix(1.0, 0.6, clamp(aa * 0.3, 0.0, 1.0));
}
