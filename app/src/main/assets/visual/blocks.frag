// A city of extruded blocks, subdivided at random, that jolts upward on kicks.
float cellHeight(vec2 id, float size) {
  ivec2 k = ivec2(floor(id * 8.0 + 0.5));
  float a = hash(k + 11), b = hash(k + 57);
  float h = a * a * a * 1.9;
  float wave = 0.5 + 0.5 * sin(dot(id, vec2(0.55, 0.35)) - uBeat * PI * 0.5);
  h += b * (0.22 * uBass + 0.55 * uKick * wave);
  return (0.06 + h) * (0.55 + 0.6 * size);
}

// Finds the block that covers a ground position: corner in xy, size in z
vec3 cell(vec2 p) {
  vec2 c = floor(p);
  if (hash(ivec2(c) + 3) < 0.24) return vec3(c, 1.0);
  vec2 h = floor(p * 2.0) * 0.5;
  if (hash(ivec2(h * 2.0) + 131) < 0.5) return vec3(h, 0.5);
  return vec3(floor(p * 4.0) * 0.25, 0.25);
}

vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 2.6) * p;
  float tilt = mix(0.55, 1.05, uSeed.y);
  vec2 dir = vec2(cos(uSeed.z * 6.28), sin(uSeed.z * 6.28));
  vec3 ro = vec3(dir * (uTravel * 0.55 + uSeed.w * 80.0), 0.0).xzy;
  ro.y = 4.0 - 0.7 * uDrop + 0.5 * uBuild;
  vec3 rd = normalize(vec3(p.x, p.y, 1.75));
  rd.yz = rot(tilt) * rd.yz;
  rd.y = -abs(rd.y) - 0.02;
  rd.xz = rot(uSeed.z * 6.28 + 0.4) * rd.xz;

  // Skip to the tallest possible roof
  float t = max(0.0, (ro.y - 3.4) / -rd.y);
  vec3 n = vec3(0, 1, 0);
  vec3 c = vec3(0);
  float h = 0.0;
  bool hit = false;
  vec2 inv = 1.0 / (abs(rd.xz) + 1e-5) * sign(rd.xz + 1e-9);
  vec3 side = vec3(0, 1, 0);
  for (int i = 0; i < 64; i++) {
    vec3 q = ro + rd * (t + 1e-3);
    c = cell(q.xz);
    h = cellHeight(c.xy, c.z);
    if (q.y < h) { hit = true; n = side; break; }
    vec2 e = (c.xy + step(vec2(0.0), rd.xz) * c.z - ro.xz) * inv;
    float tn = min(e.x, e.y);
    float roof = (ro.y - h) / -rd.y;
    if (roof < tn) { t = roof; hit = true; n = vec3(0, 1, 0); break; }
    side = e.x < e.y ? vec3(-sign(rd.x), 0, 0) : vec3(0, 0, -sign(rd.z));
    t = tn;
    if (t > 22.0) break;
  }
  if (!hit) return uBg;

  vec3 q = ro + rd * t;
  ivec2 id = ivec2(floor(c.xy * 8.0 + 0.5));
  float r = hash(id + 211);
  vec3 col;
  if (n.y > 0.5) {
    // Roofs: mostly saturated, some black, a few lit
    float dark = step(r, 0.3);
    col = uA * mix(0.95, 0.03, dark) * (0.7 + 0.5 * uKick);
    vec2 u = (q.xz - c.xy) / c.z;
    float rim = min(min(u.x, 1.0 - u.x), min(u.y, 1.0 - u.y)) * c.z;
    col = mix(col, uA * 1.6, smoothstep(0.022, 0.008, rim) * 0.6);
    if (r > 0.95) col = mix(uC, uB, 0.35) * (0.6 + 2.2 * uHat);
  } else {
    float u = n.x != 0.0 ? q.z : q.x;
    float ao = smoothstep(-0.1, 0.9, q.y / max(h, 0.2));
    float lit = n.x != 0.0 ? 0.36 : 0.07;
    col = uA * lit * ao;
    // Floors and slots
    float lines = step(0.55, hash(vec2(floor(q.y * 22.0), float(id.x) + 7.0)));
    col *= mix(0.35, 1.25, lines);
    if (n.z != 0.0) {
      float glow = step(0.72, hash(vec2(floor(q.y * 9.0) + floor(uBeat), float(id.y)))) * step(0.55, r);
      col += uB * glow * ao * (0.35 + 0.9 * uMid);
    }
  }
  float fog = exp(-max(0.0, t - 4.0) * 0.13);
  return mix(uBg, col * 1.25, fog);
}
