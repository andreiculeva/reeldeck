// A tape running, hubs turning, spools trading tape.
vec3 tape(vec2 p, float h, float px, out float al) {
  float body = box(p, vec2(1.0, 0.62)) - 0.05; al = smoothstep(px, -px, body); vec3 c0 = h < 0.5 ? uA : h < 0.8 ? uB : mix(uC, uA, 0.3), c1 = h < 0.5 ? uB : uA;
  vec3 col = c0 * (0.16 + 0.05 * p.y) * (0.95 + 0.1 * noise(p * 50.0)); col += uC * 0.25 * smoothstep(px * 2.0, 0.0, abs(body + 0.035));
  float lab = box(p - vec2(0.0, 0.10), vec2(0.86, 0.40)) - 0.03; vec3 lc = mix(uC, c0, 0.10) * 0.72; float st = p.y - 0.10; if (st < 0.10 && st > -0.32) lc = mix(c1, c0, floor((st + 0.32) / 0.105) / 3.0) * 0.8; float wr = abs(st - 0.26); lc = mix(lc, uBg, step(wr, 0.012) * step(abs(p.x), 0.70) + step(abs(st - 0.17 - 0.02 * sin(p.x * 50.0) * noise(p.xx * 20.0)), 0.010) * step(p.x, 0.35) * step(-0.62, p.x) * 0.0); col = mix(col, lc, smoothstep(px, -px, lab));
  float win = box(p - vec2(0.0, -0.02), vec2(0.46, 0.15)) - 0.05; float t = fract(uBeat / 128.0 + h), RL = mix(0.44, 0.20, t), RR = mix(0.20, 0.44, t); vec3 w = uBg + c0 * 0.02;
  for (int s = 0; s < 2; s++) { float sg = s == 0 ? -1.0 : 1.0, R = s == 0 ? RL : RR; vec2 q = p - vec2(0.40 * sg, -0.02); float r = length(q); w = mix(w, uA * (0.035 + 0.05 * step(0.5, fract(r * 70.0))) + uC * 0.10 * pow(abs(cos(atan(q.y, q.x) - 0.7)), 20.0), smoothstep(px, -px, r - R)); }
  col = mix(col, w, smoothstep(px, -px, win));
  for (int s = 0; s < 2; s++) { float sg = s == 0 ? -1.0 : 1.0; vec2 q = rot(-uTravel * 0.9 - float(s)) * (p - vec2(0.40 * sg, -0.02)); float r = length(q), a = atan(q.y, q.x); col = mix(col, uC * 0.75, smoothstep(px, -px, r - 0.135)); float teeth = r - 0.085 + 0.024 * smoothstep(0.25, 0.45, abs(fract(a / (2.0 * PI) * 6.0) - 0.5)); col = mix(col, uBg, smoothstep(px, -px, teeth)); }
  float foot = max(box(p - vec2(0.0, -0.55), vec2(0.62 + 0.10 * (-0.45 - p.y), 0.115)) - 0.01, -1.0); col = mix(col, c0 * 0.26, smoothstep(px, -px, foot)); for (int i = 0; i < 4; i++) { vec2 q = p - vec2((float(i) - 1.5) * 0.30, -0.56); col = mix(col, uBg, smoothstep(px, -px, length(q) - (i == 1 || i == 2 ? 0.030 : 0.042))); }
  vec2 sc = abs(p) - vec2(0.94, 0.56); col = mix(col, uC * 0.35 * step(0.012, abs(sc.x + sc.y)), smoothstep(px, -px, length(sc) - 0.035)); col += uC * 0.10 * smoothstep(0.30, 0.0, abs(p.x + p.y * 0.6 + 0.9 - 2.4 * fract(uBeat * 0.125 + h)) - 0.10) ; return col * (0.9 + 0.5 * uKick);
}
vec3 scene(vec2 p) {
  float px = pix(), al; vec3 bg = mix(uB, uA, 0.4) * (0.05 + 0.03 * sin(p.x * 3.0 + p.y * 5.0 + uTravel * 0.3));
  if (uSeed.x < 0.4) { vec2 q = rot((uSeed.y - 0.5) * 0.9 + 0.04 * sin(uBeat * PI * 0.5)) * p / mix(0.95, 1.5, uSeed.z); float sh = smoothstep(0.25, -0.05, box(q - vec2(0.05, -0.08), vec2(1.0, 0.62))); vec3 c = tape(q, uSeed.w, px, al); return uBg + mix(bg * (1.0 - 0.7 * sh), c, al) * 1.5; }
  float n = 0.75 + 0.5 * uSeed.y; p = rot((uSeed.z - 0.5) * 1.1) * p; vec2 g = p * n / vec2(1.16, 0.74) + uSeed.yw * 9.0; g.x += 0.5 * mod(floor(g.y), 2.0) + uTravel * 0.04 * (mod(floor(g.y), 2.0) * 2.0 - 1.0); vec2 id = floor(g); vec3 c = tape((fract(g) - 0.5) * vec2(2.32, 1.48), hash(id), px * n * 2.0, al); return uBg + mix(bg * 0.4, c, al) * 1.5;
}
