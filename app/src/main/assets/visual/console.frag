// A mixing desk working by itself.
vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 0.9) * p; p.y *= 1.0 + 0.25 * step(0.6, uSeed.y);
  float n = mix(2.0, 3.6, uSeed.z); vec2 g = p * n + vec2(uSeed.w * 40.0 + uTravel * 0.08, 0.35);
  float ch = floor(g.x), x = fract(g.x) - 0.5, h = hash(vec2(ch, 4.0)), px = pix() * n;
  float rows = floor((g.y + 8.0) / 5.0); float y = mod(g.y + 8.0, 5.0);           // one strip is 5 units tall
  float band = fract(h * 7.0), lev = mix(mix(uBass, uMid, smoothstep(0.0, 0.5, band)), uHigh, smoothstep(0.5, 1.0, band));
  lev = clamp(lev * (0.7 + 0.5 * h) + 0.15 * uKick * step(band, 0.4), 0.0, 1.0);
  vec3 col = uA * (0.018 + 0.010 * noise(g * 9.0)) + uA * 0.05 * smoothstep(px * 1.5, 0.0, abs(abs(x) - 0.5));
  vec3 c = h < 0.5 ? uA : h < 0.8 ? uB : uC;
  if (y > 2.4) {                                      // knobs
    float ky = floor(y - 2.4), id = ky + ch * 5.0 + rows * 31.0; vec2 q = vec2(x, fract(y - 2.4) - 0.5); float kh = hash(vec2(id, 6.0));
    float b = stride(uBeat * 0.25 + kh), val = mix(hash(vec2(floor(b), kh * 90.0)), hash(vec2(floor(b) + 1.0, kh * 90.0)), fract(b));
    float r = length(q), a = atan(q.x, -q.y) / PI * 0.5 + 0.5; a = 1.0 - a;
    float arc_ = (a - 0.12) / 0.76, ring = smoothstep(px, -px, abs(r - 0.40) - 0.028) * step(0.0, arc_) * step(arc_, 1.0) * step(0.18, fract(arc_ * 15.0));
    col += mix(uA, uC, step(0.9, arc_)) * ring * mix(0.07, 1.25, step(arc_, val));
    float R = 0.29; vec2 k = q / R; float rim = R + 0.010 * cos(atan(q.y, q.x) * 14.0);
    float shade = 0.10 + 0.22 * max(0.0, dot(normalize(vec3(k, 0.9)), normalize(vec3(-0.5, 0.7, 0.5))));
    col *= 1.0 - 0.7 * smoothstep(0.12, 0.0, length(q - vec2(0.05, -0.06)) - R) ;
    col = mix(col, mix(uA, uC, 0.35) * shade, smoothstep(px, -px, r - rim)); col = mix(col, mix(uA, uC, 0.4) * (shade + 0.05), smoothstep(px, -px, r - R * 0.72));
    float an = (0.12 + 0.76 * val) * 2.0 * PI; vec2 dir = vec2(-sin(an), -cos(an)) * vec2(1.0, 1.0);
    col = mix(col, uC * 1.1, smoothstep(px, -px, seg(q, dir * 0.12, dir * 0.25) - 0.022));
  } else {                                            // fader and meter
    vec2 q = vec2(x + 0.14, y - 1.2); float b = stride(uBeat * 0.25 + h * 3.0), f = mix(hash(vec2(floor(b), ch)), hash(vec2(floor(b) + 1.0, ch)), fract(b)) * 1.5 - 0.75;
    col = mix(col, uBg, smoothstep(px, -px, box(q, vec2(0.022, 1.0)) - 0.01));
    col += uC * 0.22 * smoothstep(px, 0.0, abs(fract(q.y * 5.0) - 0.5) / 5.0 - 0.004) * step(abs(abs(q.x) - 0.14), 0.05) * step(abs(q.y), 1.0);
    float cap = box(q - vec2(0.0, f), vec2(0.13, 0.17)) - 0.02;
    col *= 1.0 - 0.6 * smoothstep(0.12, 0.0, box(q - vec2(0.03, f - 0.06), vec2(0.13, 0.17)));
    col = mix(col, mix(c, uC, 0.25) * (0.28 + 0.30 * sin((q.y - f) * 34.0) * sign(q.y - f)), smoothstep(px, -px, cap));
    col = mix(col, uC * 1.1, smoothstep(px, -px, abs(q.y - f) - 0.012) * step(abs(q.x), 0.14));
    vec2 m = vec2(x - 0.30, y - 0.2); float s = m.y / 2.0, cell = floor(s * 18.0) / 18.0;
    float led = step(abs(m.x), 0.07) * step(0.0, s) * step(s, 1.0) * step(0.22, fract(s * 18.0));
    col += (cell > 0.8 ? uC : cell > 0.55 ? uB : uA) * led * mix(0.05, 1.3, step(cell, lev));
  }
  return uBg + col * 1.8;
}
