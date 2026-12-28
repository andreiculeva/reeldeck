// Turns one scene into the next. Every effect starts as exactly the old picture, ends as
// exactly the new one, and never jumps on the way.
uniform vec2 uRes;
uniform sampler2D uFrom, uTo;
uniform float uP;        // 0 to 1, already eased
uniform int uKind;
uniform float uRand, uTime;
uniform vec3 uGlowCol;
out vec4 oCol;

const float PI = 3.14159265;

float hash(ivec2 v) {
  uvec2 q = uvec2(v) * uvec2(1597334677u, 3812015801u);
  uint n = q.x ^ q.y;
  n = (n ^ (n >> 15)) * 2246822519u;
  n = (n ^ (n >> 13)) * 3266489917u;
  return float((n ^ (n >> 16)) >> 8) / 16777216.0;
}
float noise(vec2 p) {
  vec2 i = floor(p), f = p - i;
  f = f * f * (3.0 - 2.0 * f);
  ivec2 k = ivec2(i);
  return mix(mix(hash(k), hash(k + ivec2(1, 0)), f.x), mix(hash(k + ivec2(0, 1)), hash(k + ivec2(1, 1)), f.x), f.y);
}
mat2 rot(float a) { float c = cos(a), s = sin(a); return mat2(c, s, -s, c); }
vec3 dec(vec3 e) { return e * e * 4.0; }
vec3 enc(vec3 c) { return sqrt(clamp(c, 0.0, 4.0) * 0.25); }

float asp;
// p is centred with the height spanning -1 to 1; pictures mirror past their edges
vec2 toUv(vec2 p) { vec2 u = p / vec2(asp, 1.0) * 0.5 + 0.5; return 1.0 - abs(mod(u, 2.0) - 1.0); }
vec3 A(vec2 p) { return dec(texture(uFrom, toUv(p)).rgb); }
vec3 B(vec2 p) { return dec(texture(uTo, toUv(p)).rgb); }
float luma(vec3 c) { return dot(c, vec3(0.3, 0.6, 0.1)); }

// Per-pixel offset that turns the taps of a blur into fine grain instead of ghosts
float jitter() { return hash(ivec2(gl_FragCoord.xy) + ivec2(int(uTime * 60.0) * 17, 5)); }

const int TAPS = 14;

void main() {
  asp = uRes.x / uRes.y;
  vec2 p = (gl_FragCoord.xy / uRes * 2.0 - 1.0) * vec2(asp, 1.0);
  float m = uP, bell = sin(PI * m), j = jitter();
  float side = uRand < 0.5 ? -1.0 : 1.0;
  vec3 col = vec3(0.0);

  if (uKind == 0) {
    // Melt: both pictures flow along the same currents while one soaks through the other
    vec2 q = p * 1.3 + uRand * 40.0;
    vec2 flow = vec2(noise(q + vec2(0.0, uTime * 0.15)), noise(q + vec2(17.0, 9.0 - uTime * 0.15))) - 0.5;
    flow += 0.5 * (vec2(noise(q * 2.9), noise(q * 2.9 + 31.0)) - 0.5);
    vec2 drip = vec2(0.0, 0.35 + 0.5 * noise(vec2(p.x * 5.0 + uRand * 9.0, 3.0)));
    float n = 0.65 * noise(q * 1.7 + 5.0) + 0.35 * noise(q * 5.3);
    for (int i = 0; i < TAPS; i++) {
      float s = 1.0 + 0.25 * bell * ((float(i) + j) / float(TAPS) - 0.5);
      vec3 a = A(p + (flow * 1.5 + drip) * m * s);
      vec3 b = B(p - (flow * 1.5 + drip) * (1.0 - m) * s);
      float k = smoothstep(-0.32, 0.32, m * 1.64 - 0.82 + (n - 0.5) + 0.25 * (luma(b) - luma(a)) * bell);
      col += mix(a, b, k);
    }
    col /= float(TAPS);
  } else if (uKind == 1) {
    // Zoom: fly through the old picture and land in the new one
    vec2 c = 0.25 * bell * vec2(cos(uRand * 40.0), sin(uRand * 40.0));
    vec2 d = p - c;
    float k = smoothstep(0.30, 0.72, m + 0.10 * (0.5 - length(p) * 0.4));
    for (int i = 0; i < TAPS; i++) {
      float s = (float(i) + j) / float(TAPS) * 0.55 * bell;
      vec2 e = rot(side * 0.35 * bell) * d;
      vec3 a = A(c + e * exp(-1.7 * m - s));
      vec3 b = B(c + e * exp(1.5 * (1.0 - m) - s));
      col += mix(a, b, k);
    }
    col /= float(TAPS);
  } else if (uKind == 2) {
    // Swirl: wind up into a whirlpool, unwind as the new scene
    float r = length(p);
    float w = exp(-r * 0.75) * 5.2 * side;
    float k = smoothstep(0.0, 1.0, m * 1.9 - 0.45 * r / asp - 0.25);
    k = mix(k, m, 0.35);
    for (int i = 0; i < TAPS; i++) {
      float s = ((float(i) + j) / float(TAPS) - 0.5) * 0.30 * bell;
      vec3 a = A(rot(w * (m * m) + s) * p * (1.0 - 0.45 * m));
      vec3 b = B(rot(-w * (1.0 - m) * (1.0 - m) + s) * p * (1.0 - 0.45 * (1.0 - m)));
      col += mix(a, b, k);
    }
    col /= float(TAPS);
  } else if (uKind == 3) {
    // Cells: a wave of glass beads rolls across; each bead swells, twists and settles
    float n = 3.5 + floor(uRand * 3.0);
    vec2 g = p * n * 0.5;
    g.x += 0.5 * mod(floor(g.y), 2.0);
    vec2 q = fract(g) - 0.5;
    vec2 way = rot(uRand * 6.28) * vec2(1.0, 0.0);
    float delay = 0.5 + 0.42 * dot(p, way) / asp + 0.25 * (noise(p * 1.3 + uRand * 20.0) - 0.5);
    float t = smoothstep(0.0, 1.0, clamp(m * 1.9 - delay * 0.9, 0.0, 1.0));
    float lift = sin(PI * t);
    float bead = smoothstep(0.5, 0.0, length(q));   // zero at the rim, so beads join up without seams
    vec2 mid = q / (n * 0.5);
    vec2 bent = rot(side * 2.6 * lift * bead) * mid * (1.0 - 0.75 * lift * bead) - mid;
    vec2 drift = way * 0.55 * lift;
    for (int i = 0; i < TAPS; i++) {
      float s1 = 0.75 + 0.5 * (float(i) + j) / float(TAPS);
      col += mix(A(p + bent + drift * s1 * t), B(p + bent - drift * s1 * (1.0 - t)), smoothstep(0.2, 0.8, t));
    }
    col /= float(TAPS);
    col += uGlowCol * lift * bead * bead * 0.05;
  } else if (uKind == 4) {
    // Whip: one long camera pan across both pictures, blurred by its own speed
    float ang = floor(uRand * 4.0) * PI * 0.5 + 0.25 * (uRand - 0.5);
    vec2 way = vec2(cos(ang), sin(ang));
    float len = 2.0 * (abs(way.x) * asp + abs(way.y));
      float k = smoothstep(0.28, 0.72, m + 0.16 * dot(p, way) / asp);
    float bend = 0.18 * bell * sin(dot(p, vec2(-way.y, way.x)) * 2.2);
    for (int i = 0; i < TAPS; i++) {
      float s = ((float(i) + j) / float(TAPS) - 0.5) * 0.70 * bell;
      vec3 a = A(p + way * (len * m + s + bend));
      vec3 b = B(p - way * (len * (1.0 - m) - s - bend));
      col += mix(a, b, k);
    }
    col /= float(TAPS);
  } else if (uKind == 5) {
    // Bloom: the new scene burns through wherever the old one is brightest
    vec3 a0 = vec3(0.0);
    for (int i = 0; i < 6; i++) a0 += A(p + 0.10 * vec2(cos(float(i) * 1.047), sin(float(i) * 1.047)));
    float soft = luma(a0 / 6.0);
    float key = 0.55 * clamp(soft * 1.4, 0.0, 1.0) + 0.45 * noise(p * 2.1 + uRand * 30.0);
    float x = m * 1.9 - 0.45 - (1.0 - key);
    float k = smoothstep(-0.38, 0.38, x);
    float rim = exp(-x * x * 26.0) * bell;
    vec2 push = p * (0.16 * k * (1.0 - k) * 4.0);
    for (int i = 0; i < TAPS; i++) {
      float s = (float(i) + j) / float(TAPS);
      col += mix(A(p - push * s) * (1.0 + 0.6 * bell * soft), B(p + push * s), k);
    }
    col /= float(TAPS);
    col += mix(uGlowCol, a0 / 6.0, 0.6) * rim * 0.35;
  } else if (uKind == 6) {
    // Fold: space folds into a kaleidoscope and opens out again somewhere else
    float r = length(p), a = atan(p.y, p.x);
    float n = 3.0 + floor(uRand * 4.0);
    float s = PI / n;
    float turn = side * m * PI * 0.5;
    float fa = abs(mod(a + turn + s, 2.0 * s) - s);
    vec2 f = r * vec2(cos(fa), sin(fa));
    float amt = smoothstep(0.0, 1.0, bell * 1.15);
    vec2 qa = mix(p, f * (1.0 - 0.35 * m), amt);
    vec2 qb = mix(p, f * (1.0 - 0.35 * (1.0 - m)), amt);
    float k = smoothstep(0.25, 0.75, m + 0.12 * sin(fa * n * 2.0 + r * 5.0) * bell);
    for (int i = 0; i < TAPS; i++) {
      float z = 1.0 + 0.16 * bell * ((float(i) + j) / float(TAPS) - 0.5);
      col += mix(A(qa * z), B(qb * z), k);
    }
    col /= float(TAPS);
  } else if (uKind == 7) {
    // Ripple: a glass wave rolls out from the middle and leaves the new scene behind it
    vec2 c = 0.5 * vec2(cos(uRand * 50.0) * asp, sin(uRand * 50.0)) * 0.6;
    float r = length(p - c);
    float far = length(vec2(asp, 1.0)) + 0.6;
    float front = m * (far + 0.9) - 0.45;
    float x = r - front;
    float k = smoothstep(0.42, -0.42, x);
    float wave = exp(-x * x * 5.0) * bell;
    vec2 way = (p - c) / max(r, 0.02);
    float lens = wave * (0.34 * sin(x * 9.0) + 0.16);
    for (int i = 0; i < TAPS; i++) {
      float s = lens * (0.8 + 0.4 * (float(i) + j) / float(TAPS));
      col += mix(A(p - way * s), B(p - way * s * 0.8), k);
    }
    col /= float(TAPS);
    col += uGlowCol * wave * wave * 0.16;
  } else {
    // Slices: ribbons glide past each other at their own pace, sheared together at the edges
    float n = 5.0 + floor(uRand * 5.0);
    float ang = (uRand - 0.5) * 1.3;
    vec2 u = rot(ang) * p;
    float y = u.y * n * 0.5 - 0.5;
    int id = int(floor(y));
    float join = smoothstep(0.28, 0.72, fract(y));
    float t0 = smoothstep(0.0, 1.0, clamp(m * 1.5 - 0.5 * hash(ivec2(id, 31)), 0.0, 1.0));
    float t1 = smoothstep(0.0, 1.0, clamp(m * 1.5 - 0.5 * hash(ivec2(id + 1, 31)), 0.0, 1.0));
    float d0 = hash(ivec2(id, 77)) - 0.5, d1 = hash(ivec2(id + 1, 77)) - 0.5;
    d0 = sign(d0) * (0.9 + 1.4 * abs(d0)); d1 = sign(d1) * (0.9 + 1.4 * abs(d1));
    float outA = mix(d0 * t0, d1 * t1, join), inB = mix(d0 * (1.0 - t0), d1 * (1.0 - t1), join);
    float t = mix(t0, t1, join), sp = sin(PI * t);
    vec2 way = vec2(1.0, 0.0) * rot(ang);
    float k = smoothstep(0.2, 0.8, t);
    for (int i = 0; i < TAPS; i++) {
      float s = ((float(i) + j) / float(TAPS) - 0.5) * 0.45 * sp;
      col += mix(A(p + way * (outA + s)), B(p - way * (inB - s)), k);
    }
    col /= float(TAPS);
    col += uGlowCol * exp(-pow((fract(y) - 0.5) * 9.0, 2.0)) * sp * 0.05;
  }
  oCol = vec4(enc(col), 1.0);
}
