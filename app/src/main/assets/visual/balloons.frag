// Balloons rising past the camera.
vec3 scene(vec2 p) {
  float px = pix(); vec3 col = mix(uB, uA, 0.5 + 0.4 * p.y) * (0.10 + 0.12 * exp(-length(p - vec2(0.0, 0.6)) * 1.2)); vec3 L = normalize(vec3(-0.5, 0.7, 0.55));
  for (int k = 0; k < 5; k++) { float f = float(k), s = mix(3.4, 0.95, f / 4.0) * mix(0.85, 1.2, uSeed.x); vec2 g = p * s * vec2(0.72, 0.42) + vec2(f * 0.43 + uSeed.y * 20.0 + 0.05 * sin(uBeat * PI * 0.25 + f), -uTravel * (0.05 + 0.035 * f) + f * 0.7), id = floor(g); 
    for (int j = -1; j <= 0; j++) { vec2 c = id + vec2(0.0, float(j)); float h = hash(c + f * 23.0); if (h < 0.35) continue; vec2 q = (g - c - vec2(0.5 + (h - 0.65) * 0.5, 0.72)) / vec2(0.72, 0.42); q.x += 0.05 * sin(uBeat * PI * 0.5 + h * 9.0); float sq = 1.0 + 0.07 * uKick; vec2 b = q / vec2(0.40 * sq, 0.48 / sq); b.x /= 1.0 + 0.22 * clamp(b.y, -1.0, 1.0); float r = length(b), pw = px * s * 2.4; vec3 bc = h < 0.58 ? uA : h < 0.8 ? uB : uC * 0.9; 
      vec2 st = q - vec2(0.03 * sin(q.y * 9.0 + h * 9.0 + uBeat), 0.0); float str = smoothstep(0.006 + pw * 0.4, 0.0, abs(st.x)) * step(q.y, -0.48) * step(-1.55, q.y); col = mix(col, uC * 0.5, str * 0.6);
      float kn = seg(q, vec2(0.0, -0.49), vec2(0.0, -0.53)) - 0.03; vec3 n = vec3(b, sqrt(max(0.0, 1.0 - r * r))); float dif = max(0.0, dot(n, L)), rim = pow(1.0 - n.z, 2.0); vec3 sh = bc * (0.14 + 0.62 * dif + 0.35 * rim) + uC * smoothstep(0.93, 0.97, dot(n, normalize(vec3(-0.45, 0.55, 0.7)))) * 0.9 + bc * 0.45 * max(0.0, dot(n, normalize(vec3(0.6, -0.6, 0.3)))); sh *= 0.45 + 0.55 * f / 4.0; col = mix(col, sh, max(smoothstep(1.0 + pw * 2.0, 1.0, r), smoothstep(pw, -pw, kn))); } }
  return uBg + col * 1.2;
}
