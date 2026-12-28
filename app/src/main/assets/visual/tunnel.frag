// Endless neon frames. The number of sides is picked per cut.
vec3 scene(vec2 p) {
  float sides = uSeed.x < 0.4 ? 3.0 : uSeed.x < 0.7 ? 4.0 : uSeed.x < 0.88 ? 6.0 : 24.0;
  float len0 = length(p);
  float twist = (uSeed.y - 0.5) * 1.4 * (1.0 + 2.0 * uBuild);
  float spin = 0.12 * uTravel * sign(uSeed.z - 0.5) + stepBeat(4.0) * PI / sides * step(0.55, uSeed.w);
  if (sides == 3.0) spin += PI; 
  vec2 q = rot(spin + twist / (len0 + 0.35)) * p;

  float s = PI / sides;
  float a = atan(q.x, q.y);
  float face = floor((a + s) / (2.0 * s));
  a = mod(a + s, 2.0 * s) - s;
  float r = length(q) * cos(a);           // distance to the wall
  float along = length(q) * sin(a) / (r * tan(s) + 1e-4); // -1..1 across the wall
  float z = 0.75 / max(r, 0.004);
  float zz = z + uTravel * 1.1;
  float id = floor(zz);
  float f = fract(zz) - 0.5;
  float aa = fwidth(z) * 0.75 + 1e-4;

  float fade = exp(-z * 0.085) * smoothstep(0.0, 0.05, r);
  float pick = mod(id, 4.0);
  vec3 tint = pick < 1.0 ? uB : pick < 3.0 ? uA : mix(uA, uC, 0.65);
  float hitRing = exp(-3.5 * abs(id - floor(uTravel * 1.1) - 1.0 - 6.0 * fract(uBeat)));

  float wide = pick < 1.0 ? 0.10 : 0.045;
  float frame = smoothstep(wide + aa, wide - aa, abs(f));
  float halo = exp(-abs(f) * 7.0) * 0.16;
  // Some frames are broken into dashes
  float dash = hash(vec2(id, 5.0)) < 0.35 ? step(0.0, sin(along * 14.0)) : 1.0;
  vec3 col = tint * (frame * dash + halo) * (0.75 + 1.1 * uKick + 2.0 * hitRing);

  // LED dots on every other wall panel
  float panel = step(0.5, hash(vec2(id, face)));
  vec2 g = vec2(along * 11.0, fract(zz) * 9.0);
  vec2 gd = fract(g) - 0.5;
  float ga = clamp(fwidth(z) * 9.0, 0.02, 0.6);
  float dot_ = smoothstep(0.30 + ga, 0.30 - ga, length(gd)) * step(ga, 0.55);
  float level = step(hash(floor(g) + id * 17.0 + floor(uBeat * 2.0)), 0.25 + 0.6 * uMid);
  col += uB * dot_ * level * panel * smoothstep(0.12, 0.25, abs(f)) * 0.55 * step(abs(f), 0.42);

  // Rails along the corners
  float edge = (1.0 - abs(along)) * r * tan(s);
  float px = 2.0 / min(uRes.x, uRes.y);
  float rail = smoothstep(0.006 + px, 0.006 - px, edge);
  if (sides < 20.0) col += mix(uA, uC, 0.4) * rail * 0.9;

  col *= fade;
  col += uA * exp(-len0 * 9.0) * (0.25 + 1.3 * uKick);
  return uBg + col * 1.35;
}
