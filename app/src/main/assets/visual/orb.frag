// Nested shells of tiles around a hot core. Kicks throw the plates outward.
vec3 shell(vec3 ro, vec3 rd, float R, float id, bool back, inout float cover, float px) {
  float b = dot(ro, rd), c = dot(ro, ro) - R * R, h = b * b - c;
  if (h < 0.0) return vec3(0.0);
  float t = back ? -b + sqrt(h) : -b - sqrt(h);
  vec3 q = (ro + rd * t) / R;
  float dir = mod(id, 2.0) < 1.0 ? 1.0 : -1.0;
  q.xz = rot(dir * (uTravel * 0.22 + stepBeat(2.0) * 0.26) + id * 1.7) * q.xz;
  q.xy = rot(0.5 * id + uSeed.x * 6.0) * q.xy;
  float lat = asin(clamp(q.y, -1.0, 1.0)), lon = atan(q.z, q.x);
  float rows = 10.0 + floor(uSeed.y * 3.0) * 4.0;
  float ry = (lat / PI + 0.5) * rows, row = floor(ry);
  float cols = max(4.0, floor(cos((row + 0.5) / rows * PI - PI * 0.5) * rows * 1.8));
  float cx = (lon / (2.0 * PI) + 0.5) * cols, col_ = mod(floor(cx), cols);
  vec2 f = vec2(fract(cx), fract(ry)) - 0.5;
  float r = hash(vec2(col_ + row * 91.0, id * 13.0 + floor(uSeed.z * 60.0)));
  // Plates come and go one by one, each on its own slow cycle
  float dens = 0.32 + 0.22 * uEnergy - 0.06 * id + 0.16 * sin(uBeat * PI / 8.0 + 6.2832 * fract(r * 211.0));
  float there = smoothstep(0.0, 0.05, dens - r);
  if (there <= 0.0) return vec3(0.0);
  float w = max(abs(f.x), abs(f.y));
  float aa = clamp(rows * px * 1.4, 0.01, 0.3);
  float size = 0.46 * (0.55 + 0.45 * there);
  float plate = smoothstep(size + aa, size - aa, w) * there;
  float rim = plate * smoothstep(size - 0.10 - aa, size - 0.04, w);
  float lit = step(0.80, fract(r * 57.0));
  vec3 n = normalize(q) * (back ? -1.0 : 1.0);
  float shade = 0.12 + 0.5 * max(0.0, dot(normalize(ro + rd * t), normalize(vec3(-0.5, 0.7, -0.6))));
  vec3 c0 = fract(r * 31.0) < 0.7 ? uA : uB;
  vec3 col = c0 * shade * 0.55 + c0 * rim * (0.9 + 1.4 * uKick) + uC * lit * (0.25 + 1.8 * uHat);
  col *= back ? 0.42 : 1.0;
  float vis = plate * cover;
  cover *= 1.0 - plate * 0.94;
  return col * vis;
}

vec3 scene(vec2 p) {
  float px = 2.0 / min(uRes.x, uRes.y);
  p *= 1.02 - 0.12 * uDrop;
  vec3 ro = vec3(0, 0, -3.3), rd = normalize(vec3(p, 2.15));
  float cover = 1.0;
  vec3 col = vec3(0.0);
  float push = 0.10 * uBass + 0.20 * uKick * (0.5 + 0.5 * uEnergy) + 0.35 * uDrop;
  for (int i = 3; i >= 0; i--) {
    float fi = float(i);
    col += shell(ro, rd, 0.62 + 0.20 * fi + push * (0.3 + 0.35 * fi), fi, false, cover, px);
  }
  float d = length(p);
  float core = smoothstep(0.42, 0.10, d);
  vec3 hot = mix(uA, uC, smoothstep(0.32, 0.05, d)) * core * (0.65 + 1.3 * uKick + 0.6 * uBass);
  col += hot * cover;
  cover *= 1.0 - 0.85 * core;
  for (int i = 0; i < 4; i++) {
    float fi = float(i);
    col += shell(ro, rd, 0.62 + 0.20 * fi + push * (0.3 + 0.35 * fi), fi, true, cover, px);
  }
  // Light spilling into the room
  col += uA * exp(-d * 1.9) * (0.05 + 0.22 * uKick) * cover;
  vec2 way = p / max(d, 1e-3);
  float ray = pow(noise(way * 3.5 + vec2(20.0 + uTravel * 0.35, 31.0)), 3.0);
  col += uB * ray * exp(-d * 1.4) * 0.5 * cover * (0.4 + uMid);
  return uBg + col * 1.25;
}
