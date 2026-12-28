// A keyboard playing itself.
vec3 scene(vec2 p) {
  float persp = uSeed.x < 0.5 ? 0.0 : 0.35, w = 1.0 / (1.0 + persp * (p.y + 0.6)); p = rot((uSeed.y - 0.5) * 0.9) * p; vec2 q = p / w * vec2(1.0, 1.0); float px = pix() * 1.3, scale_ = mix(3.2, 5.4, uSeed.z);
  float rowsY = q.y * 0.62 + 0.5 * step(0.55, uSeed.w) , rw = floor(rowsY + 0.5); float y = rowsY - rw + 0.5; float x = q.x * scale_ + rw * 3.0 + uTravel * 0.10 * (mod(rw, 2.0) * 2.0 - 1.0), id = floor(x), f = fract(x);
  float dens = 0.60; vec3 col; 
  float b = floor(uBeat * 2.0), fr = fract(uBeat * 2.0); float on = max(step(dens, hash(vec2(id + rw * 57.0, b))) * smoothstep(0.0, 0.12, fr), step(dens, hash(vec2(id + rw * 57.0, b - 1.0))) * (1.0 - smoothstep(0.0, 0.5, fr))) * uEnergy;
  vec3 c = hash(vec2(id, 9.0)) < 0.6 ? uA : uB; float gap_ = smoothstep(0.02, 0.05, min(f, 1.0 - f)); vec3 white = mix(uC, uA, 0.06) * (0.42 + 0.30 * smoothstep(0.0, 0.25, y) - 0.10 * y); col = mix(white, c * 1.15 * (0.6 + 0.6 * y), on); col *= gap_; col *= smoothstep(0.02, 0.05, y); col += uC * smoothstep(0.02, 0.0, abs(y - 0.07)) * 0.10;
  float oct = mod(floor(x + 0.5), 7.0); float has = (oct == 1.0 || oct == 2.0 || oct == 4.0 || oct == 5.0 || oct == 6.0) ? 1.0 : 0.0; float bx = fract(x + 0.5) - 0.5, bid = floor(x + 0.5) + 200.0; float bo = max(step(0.72, hash(vec2(bid + rw * 31.0, b))) * smoothstep(0.0, 0.12, fr), step(0.72, hash(vec2(bid + rw * 31.0, b - 1.0))) * (1.0 - smoothstep(0.0, 0.5, fr))) * uEnergy;
  float bk = box(vec2(bx, (y - 0.72) * 1.0), vec2(0.27, 0.32 - 0.02 * bo)); if (has > 0.5) { col *= 1.0 - 0.55 * smoothstep(0.10, 0.0, box(vec2(bx - 0.07, y - 0.69), vec2(0.27, 0.32))); vec3 k = uBg + uA * 0.02 + uC * 0.16 * smoothstep(0.05, 0.0, abs(bx + 0.17) - 0.02) * step(0.46, y) + uC * 0.10 * step(y, 0.46); k = mix(k, uB * (0.8 + 0.5 * y), bo); col = mix(col, k, smoothstep(px * scale_, -px, bk)); }
  float rail = smoothstep(0.955, 0.965, y); col = mix(col, uA * 0.35 * (0.6 + 0.8 * uKick), rail); return uBg + col * 1.15;
}
