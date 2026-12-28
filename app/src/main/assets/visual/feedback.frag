// Compression-style smearing: blocks refuse to update and drag the old picture along.
uniform vec2 uRes;
uniform sampler2D uCur, uPrev;
uniform float uSmear, uTime, uT;
uniform sampler2D uFacts, uSmall;   // see measure.frag; a small, soft copy of the picture
uniform float uContrast;
uniform vec3 uBg, uA, uB, uC;
out vec4 oCol;

float hash(ivec2 v) {
  uvec2 q = uvec2(v) * uvec2(1597334677u, 3812015801u);
  uint n = q.x ^ q.y;
  n = (n ^ (n >> 15)) * 2246822519u;
  n = (n ^ (n >> 13)) * 3266489917u;
  return float((n ^ (n >> 16)) >> 8) / 16777216.0;
}
float luma(vec3 c) { return dot(c, vec3(0.3, 0.6, 0.1)); }

// Four steps from black to highlight. The palette's darker colour always takes the lower step.
const vec3 EYE = vec3(0.25, 0.62, 0.13);
vec3 darker() { return mix(uA, uB, smoothstep(-0.06, 0.06, dot(uA - uB, EYE))); }
vec3 steps(float g) {
  vec3 low = darker(), mid = uA + uB - low;
  low *= min(1.0, 0.40 * dot(mid, EYE) / (dot(low, EYE) + 1e-4));
  vec3 c = mix(uBg * 0.4, low, smoothstep(0.20, 0.40, g));
  c = mix(c, mid, smoothstep(0.50, 0.62, g));
  return mix(c, uC, smoothstep(0.88, 0.98, g));
}

// Whatever a scene does, the finished picture has black, light and something in between:
// its own range is measured and stretched to fill the screen's, and a picture that is all
// one colour gets a second one.
vec3 grade(vec3 e, vec2 uv) {
  vec3 c = e * e * 4.0;
  vec3 f = texture(uFacts, vec2(0.25, 0.5)).rgb * 1.6;
  float varied = texture(uFacts, vec2(0.75, 0.5)).r;
  float l = dot(c, EYE), g = pow(l, 0.4);
  float lo = min(f.r, f.b - 0.10), hi = max(f.b, 0.42);
  // Compare with the surroundings too, so that detail inside large bright areas comes out
  vec3 s = vec3(0.0);
  for (int i = 0; i < 8; i++) { float a = float(i) * 2.4; vec3 q = texture(uSmall, uv + vec2(cos(a), sin(a)) * vec2(uRes.y / uRes.x, 1.0) * (0.02 + 0.0125 * float(i))).rgb; s += q * q * 0.5; }
  float around = pow(dot(s, EYE), 0.4);
  float narrow = smoothstep(0.62, 0.30, hi - lo);                // how little range there is
  float gain = clamp(0.80 / max(hi - lo, 0.05), 0.55, 3.4);
  float g2 = 0.09 + (g - lo) * gain + (g - around) * (0.35 + 1.1 * narrow);
  // Light pictures keep their light, but not everywhere: the middle comes down
  float middle = clamp(0.09 + (f.g - lo) * gain, 0.0, 1.0);
  g2 = clamp(g2, 0.0, 1.05);
  g2 = pow(g2, mix(1.0, 1.9, smoothstep(0.50, 0.85, middle)));
  g2 = mix(g2, smoothstep(0.0, 1.0, g2), 0.45);
  float amount = min(1.0, uContrast * 1.25);
  float g3 = mix(g, g2, amount), l3 = pow(max(g3, 0.0), 2.5);
  vec3 o = c * (l3 / (l + 1e-4));
  // White that has been turned down looks dirty: give it the darker colour instead
  float pale = smoothstep(0.45, 0.85, min(c.r, min(c.g, c.b)) / (max(c.r, max(c.g, c.b)) + 1e-3));
  vec3 low = darker();
  o = mix(o, low * l3 / (dot(low, EYE) + 0.02), pale * smoothstep(0.60, 0.20, l3 / (l + 1e-4)) * amount * 0.9);
  float one = smoothstep(0.16, 0.05, varied) * amount;
  o = mix(o, steps(g3), one * 0.85);
  return sqrt(clamp(o, 0.0, 4.0) * 0.25);
}

void main() {
  vec2 uv = gl_FragCoord.xy / uRes;
  vec3 cur = grade(texture(uCur, uv).rgb, uv);
  if (uSmear < 0.004) { oCol = vec4(cur, 1.0); return; }
  float block = floor(min(uRes.x, uRes.y) / 45.0);
  ivec2 id = ivec2(gl_FragCoord.xy / block);
  ivec2 big = id / 4;
  vec2 mid = (vec2(id) + 0.5) * block / uRes;
  // Motion comes from the brightness slope of the new picture at the block centre
  vec2 e = 2.0 * block / uRes;
  float l = luma(texture(uCur, mid - vec2(e.x, 0)).rgb), r = luma(texture(uCur, mid + vec2(e.x, 0)).rgb);
  float d = luma(texture(uCur, mid - vec2(0, e.y)).rgb), u = luma(texture(uCur, mid + vec2(0, e.y)).rgb);
  vec2 move = vec2(r - l, u - d) * 0.045;
  move += (vec2(hash(big + 5), hash(big + 91)) - 0.5) * 0.012;
  move.x *= uRes.y / uRes.x;
  vec3 old = texture(uPrev, uv + move * uSmear * 1.6).rgb;
  float stick = mix(hash(id + 17), hash(big + 43), 0.6);
  float keep = smoothstep(stick - 0.30, stick + 0.30, uSmear * 1.25);
  keep *= 0.55 + 0.42 * min(1.0, uSmear * 1.6);
  oCol = vec4(mix(cur, old, keep), 1.0);
}
