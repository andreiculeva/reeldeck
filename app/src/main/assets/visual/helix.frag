// Twin strands winding past the camera.
vec3 scene(vec2 p) {
  p = rot((uSeed.x - 0.5) * 2.4) * p * mix(0.8, 1.15, uSeed.y);
  float t = uTravel * 0.55, px = pix();
  vec3 col = uB * 0.04 + uA * 0.05 * exp(-abs(p.x) * 1.4);
  int copies = uSeed.z < 0.5 ? 1 : 3;
  for (int c = 0; c < copies; c++) {
    float off = copies == 1 ? 0.0 : (float(c) - 1.0) * 1.15, sc = copies == 1 ? 1.0 : 1.35;
    vec2 q = (p - vec2(off, 0.0)) * sc;
    float w = 0.46 + 0.07 * uBass, tw = 2.3, ph = t + float(c) * 1.3, step_ = 0.13;
    float row0 = floor(q.y / step_);
    for (int k = -1; k <= 1; k++) {
      float row = row0 + float(k), y = (row + 0.5) * step_;
      float a = y * tw + ph, x = sin(a) * w, z = cos(a);
      float d = abs(q.y - y), h = hash(vec2(row, float(c)));
      float lit = pulse(fract(uBeat - y * 0.25), 2.5);
      vec3 lc = h < 0.5 ? uA : uB, rc = h < 0.5 ? uB : uC * 0.8;
      if (abs(q.x) < abs(x)) {
        float bar = smoothstep(0.016 + px, 0.016 - px, d);
        float depth = 0.5 + 0.5 * (q.x / max(abs(x), 0.01)) * z * sign(x);
        col = mix(col, (q.x * sign(x) > 0.0 ? lc : rc) * (0.25 + 0.55 * depth + 1.3 * lit), bar);
      }
      // Back bead first, front bead over it
      for (int s = 0; s < 2; s++) {
        float sg = (z > 0.0) == (s == 1) ? 1.0 : -1.0, zz = z * sg;
        vec2 b = q - vec2(x * sg, y);
        float R = 0.062 + 0.022 * zz + 0.02 * lit, r = length(b);
        vec3 n = vec3(b / R, sqrt(max(0.0, 1.0 - r * r / (R * R))));
        float dif = clamp(dot(n, normalize(vec3(-0.5, 0.6, 0.6))), 0.0, 1.0);
        vec3 bc = sg > 0.0 ? uA : uB;
        vec3 sh = bc * (0.08 + 0.9 * dif) * (0.45 + 0.55 * (zz * 0.5 + 0.5)) + uC * pow(dif, 24.0) * 0.8 + bc * lit * 0.9;
        col = mix(col, sh, smoothstep(R + px, R - px, r));
      }
    }
  }
  return uBg + col * 1.3;
}
