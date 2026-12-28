// A record on the deck. It pulls forward on every kick.
vec3 scene(vec2 p) {
  float px = pix();
  p *= mix(0.75, 1.15, uSeed.x);
  p += (uSeed.yz - 0.5) * vec2(0.9, 0.5);
  p.y *= mix(1.0, 1.9, step(0.6, uSeed.w));   // sometimes seen from a low angle
  float r = length(p), a = atan(p.y, p.x);
  float spin = uTravel * 1.1;
  vec3 col = uA * 0.02 * (0.5 + noise(p * 40.0));
  float strobe = smoothstep(0.35, 0.6, sin(a * 90.0 - spin * 0.0 + uTravel * 2.0)) * step(abs(r - 1.10), 0.022);
  col += uC * strobe * 0.6;
  float disc = smoothstep(1.02 + px, 1.02 - px, r);
  float groove = 0.5 + 0.5 * sin(r * 260.0 + 1.5 * noise(vec2(a * 3.0 + spin, r * 20.0)));
  float track = smoothstep(0.012, 0.0, abs(fract(r * 6.0 + 0.1) - 0.5) - 0.012);
  float sheen = pow(abs(cos(a - 0.9)), 26.0) + 0.6 * pow(abs(cos(a + 0.35)), 60.0);
  float wob = 0.6 + 0.4 * noise(vec2(r * 60.0, floor(uTravel * 0.0)));
  vec3 vinyl = uA * (0.012 + 0.05 * groove) + mix(uA, uC, 0.55) * sheen * (0.25 + 0.55 * groove) * wob * (0.6 + 0.9 * uKick);
  vinyl *= 1.0 - 0.7 * track;
  vinyl += uB * exp(-pow((r - 0.4 - fract(uBeat) * 0.65) * 20.0, 2.0)) * 0.6 * pulse(fract(uBeat), 1.5);
  col = mix(col, vinyl, disc);
  vec2 q = rot(-spin) * p;
  float lab = smoothstep(0.37 + px, 0.37 - px, r);
  float k = floor(uSeed.y * 4.0);
  float art = k < 1.0 ? step(0.0, q.x) : k < 2.0 ? step(0.5, fract(q.x * 9.0)) : k < 3.0 ? step(0.0, sin(atan(q.y, q.x) * 8.0)) : step(0.5, fract(length(q - vec2(0.1, 0.0)) * 11.0));
  vec3 label = mix(uA, uB, art) * (0.85 + 0.3 * uKick);
  label = mix(label, uC, smoothstep(0.012, 0.0, abs(r - 0.33)) + step(abs(q.y + 0.13), 0.012) * step(abs(q.x), 0.14));
  col = mix(col, label, lab);
  col = mix(col, uBg, smoothstep(0.025 + px, 0.025 - px, r));
  // Tone arm
  vec2 base = vec2(1.45, 0.85), tip = vec2(0.52 - 0.10 * fract(uBeat / 64.0), -0.42);
  vec2 mid = vec2(1.18, -0.25);
  float arm = min(seg(p, base, mid), seg(p, mid, tip));
  float sh = min(seg(p + vec2(0.05, 0.06), base, mid), seg(p + vec2(0.05, 0.06), mid, tip));
  col *= 1.0 - 0.6 * smoothstep(0.06, 0.0, sh);
  col = mix(col, uC * (0.35 + 0.5 * smoothstep(0.03, 0.0, arm)), smoothstep(0.028 + px, 0.028 - px, arm));
  float head = box(rot(-0.5) * (p - tip), vec2(0.045, 0.09));
  col = mix(col, uB * 0.9, smoothstep(px, -px, head));
  float piv = length(p - base);
  col = mix(col, uC * (0.15 + 0.3 * step(0.10, piv)), smoothstep(0.17 + px, 0.17 - px, piv));
  return uBg + col * 1.6;
}
