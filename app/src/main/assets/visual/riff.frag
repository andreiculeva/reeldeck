// The performance: moves that hit the whole picture on the beat, colours that flip, and the
// club lights in front of it. Each move is nothing at all at strength 0, so it can swell and
// fade without a jump. uWas is the strength half a frame earlier: the difference is motion blur.
uniform vec2 uRes;
uniform sampler2D uImg;
uniform ivec2 uKind;
uniform vec2 uNow, uWas;      // strength of the two moves
uniform vec4 uRnd;            // two random numbers for each
uniform float uBeat, uTime, uTravel, uKick, uHat, uBass, uHigh;
uniform float uFlip;          // part of the picture turned negative
uniform vec2 uFlipRnd;
uniform float uInk;           // everything pressed into the palette
uniform int uRig;             // which lights are on
uniform float uLights;
uniform vec2 uRigRnd;
uniform vec3 uBg, uA, uB, uC;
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
  vec2 i = floor(p), f = p - i; f = f * f * (3.0 - 2.0 * f); ivec2 k = ivec2(i);
  return mix(mix(hash(k), hash(k + ivec2(1, 0)), f.x), mix(hash(k + ivec2(0, 1)), hash(k + ivec2(1, 1)), f.x), f.y);
}
mat2 rot(float a) { float c = cos(a), s = sin(a); return mat2(c, s, -s, c); }
vec3 dec(vec3 e) { return e * e * 4.0; }
vec3 enc(vec3 c) { return sqrt(clamp(c, 0.0, 4.0) * 0.25); }
float ease(float x) { x = clamp(x, 0.0, 1.0); return x * x * (3.0 - 2.0 * x); }

vec2 asp;

vec2 move(vec2 p, int kind, float a, vec2 r) {
  if (kind == 0 || a < 0.002) return p;
  float side = r.x < 0.5 ? -1.0 : 1.0;
  int salt = int(r.y * 9999.0);
  if (kind == 1) {                               // punch in, tilting
    vec2 c = (vec2(r.x, r.y) - 0.5) * 0.7;
    return rot(0.30 * side * a) * (p - c) / (1.0 + 1.1 * a) + c;
  }
  if (kind == 2) {                               // ribbons thrown sideways
    float n = 3.0 + floor(r.y * 9.0);
    vec2 q = r.x < 0.65 ? p : p.yx;
    float h = hash(ivec2(int(floor(q.y * n * 0.5)), salt)) - 0.5;
    q.x += a * (h + 0.25 * sign(h)) * 1.7;
    return r.x < 0.65 ? q : q.yx;
  }
  if (kind == 3) {                               // folded down the middle
    vec2 q = rot(r.y * 3.0) * p;
    q.x = mix(q.x, abs(q.x) - 0.25, a);
    return rot(-r.y * 3.0) * q;
  }
  if (kind == 4) return p * (1.0 + a * (2.0 + 2.0 * floor(r.y * 2.0)));     // bursts into a wall of copies
  if (kind == 5) return p + vec2(0.0, 2.0 * side * a);                       // the picture rolls like a bad signal
  if (kind == 6) {                               // everything past a line is pulled out into streaks
    vec2 q = rot(floor(r.x * 4.0) * PI * 0.5) * p;
    float line = (r.y - 0.5) * 0.9;
    q.x = mix(q.x, min(q.x, line), a);
    return rot(-floor(r.x * 4.0) * PI * 0.5) * q;
  }
  if (kind == 7) {                               // shock wave
    float l = length(p), R = (1.0 - a) * 2.1, d = (l - R) * 3.2;
    return p - p / max(l, 0.05) * exp(-d * d) * 0.55 * sqrt(a);
  }
  if (kind == 8) return rot(2.4 * side * a * exp(-length(p) * 0.9)) * p;     // whirl
  if (kind == 9) {                               // tiles fly out of place
    float n = 2.0 + floor(r.x * 4.0);
    ivec2 id = ivec2(floor(p * n * 0.5 + 0.5));
    vec2 h = vec2(hash(id + salt), hash(id + salt + 77)) - 0.5;
    return hash(id + salt + 31) < 0.7 ? p + h * 2.0 * a : p;
  }
  if (kind == 10) {                              // zigzag
    float y = (r.x < 0.5 ? p.y : p.x) * (3.0 + floor(r.y * 5.0));
    float z = (abs(fract(y * 0.5) - 0.5) * 4.0 - 1.0) * 0.45 * a;
    return p + (r.x < 0.5 ? vec2(z, 0.0) : vec2(0.0, z));
  }
  if (kind == 11) {                              // kaleidoscope
    float n = 3.0 + floor(r.x * 5.0), s = PI / n, l = length(p), t = atan(p.y, p.x) + r.y * 6.0;
    t = abs(mod(t, 2.0 * s) - s);
    return mix(p, l * vec2(cos(t), sin(t)), a);
  }
  if (kind == 12) {                              // split in two, halves sliding apart
    vec2 q = rot(r.y * PI) * p;
    q.x += (q.y > 0.0 ? 1.0 : -1.0) * 1.1 * a * side;
    return rot(-r.y * PI) * q;
  }
  if (kind == 13) return p * mix(1.0, 0.25 + 0.75 * dot(p, p) / (0.4 + dot(p, p)), a);  // lens bulge
  // slats turning over
  float n = 4.0 + floor(r.x * 6.0);
  vec2 q = r.y < 0.5 ? p : p.yx;
  float c = (floor(q.x * n * 0.5) + 0.5) / (n * 0.5);
  q.x = c + (q.x - c) * (1.0 - 1.9 * a);
  return r.y < 0.5 ? q : q.yx;
}

vec3 pic(vec2 p) { vec2 u = p / asp * 0.5 + 0.5; return dec(texture(uImg, 1.0 - abs(mod(u, 2.0) - 1.0)).rgb); }

// ---- Lights --------------------------------------------------------------------------------
// A 16-step pattern per lamp, with soft edges: 0 to 1
float seq(int lamp, float rate, float share) {
  float b = uBeat * rate; int s = int(floor(b)); float f = b - floor(b);
  int salt = int(uRigRnd.y * 999.0);
  float now = step(hash(ivec2(lamp + salt, s & 15)), share), next = step(hash(ivec2(lamp + salt, (s + 1) & 15)), share);
  return mix(now * mix(1.0, 0.35, f), next, ease((f - 0.80) / 0.20));
}
// Swings to a new angle on every other beat
float aim(int lamp, float every) {
  float b = uBeat / every; int s = int(floor(b)); int salt = int(uRigRnd.x * 999.0);
  return mix(hash(ivec2(lamp, s + salt)), hash(ivec2(lamp, s + salt + 1)), ease((b - floor(b)) * 1.8 - 0.8)) - 0.5;
}
vec3 lamp(int i) { int k = i % 3; return k == 0 ? uA : k == 1 ? uB : mix(uC, uA, 0.35); }

vec3 rig(vec2 p) {
  vec3 c = vec3(0.0);
  float haze = 0.45 + 0.9 * noise(p * 2.0 + vec2(uTime * 0.5, -uTime * 0.3));
  if (uRig == 1) {                               // moving heads: thick beams crossing
    for (int i = 0; i < 8; i++) {
      float x = (float(i / 2) - 1.5) / 1.5 * asp.x * 0.85; bool top = (i & 1) == 0;
      vec2 o = vec2(x, top ? asp.y + 0.10 : -asp.y - 0.10), q = p - o; if (!top) q.y = -q.y;
      float a = aim(i, 2.0) * 1.7 + 0.12 * sin(uTime * 1.3 + float(i));
      vec2 d = vec2(sin(a), -cos(a));
      float along = dot(q, d), off = abs(q.x * d.y - q.y * d.x), w = 0.018 + 0.075 * along;
      if (along > 0.0) c += lamp(i) * exp(-off * off / (w * w)) * (0.9 / (1.0 + 0.9 * along)) * haze * seq(i, 1.0, 0.62);
    }
    return c * 1.5;
  }
  if (uRig == 2) {                               // laser fans
    for (int k = 0; k < 2; k++) {
      vec2 o = k == 0 ? vec2(-asp.x * 0.95, -asp.y * 0.95) : vec2(asp.x * 0.95, -asp.y * 0.95);
      if (uRigRnd.x < 0.5) o.y = -o.y;
      vec2 q = p - o; float a = atan(q.y, q.x), l = length(q);
      float mid = atan(-o.y, -o.x) + 0.35 * aim(k, 2.0), open = 0.35 + 0.75 * (0.5 + aim(k + 9, 1.0));
      float d = mod(a - mid + PI, 2.0 * PI) - PI, n = 9.0;
      float u = d / open * n * 0.5 + n * 0.5, id = floor(u);
      if (id >= 0.0 && id < n) {
        float e = abs(fract(u) - 0.5) * open * 2.0 / n * l;      // distance to the ray
        float line = exp(-e * e / 0.00003) * 2.2 + exp(-e * 42.0) * 0.30;
        c += (k == 0 ? uA : uB) * line * haze * seq(int(id) + k * 11, 2.0, 0.55);
      }
    }
    return c;
  }
  if (uRig == 3) {                               // the wall behind the stage blows through
    vec2 q = p - vec2(aim(1, 4.0) * 0.9, aim(2, 4.0) * 0.5); float l = length(q), a = atan(q.y, q.x);
    for (int i = 0; i < 3; i++) {
      float t = a * float(4 + i * 3) + (i == 1 ? -1.0 : 1.0) * uTravel * 0.35 + float(i);
      c += lamp(i) * pow(0.5 + 0.5 * cos(t), 14.0) * exp(-l * 0.55) * smoothstep(0.30, 1.15, l) * (0.3 + 1.2 * uKick);
    }
    return c * 0.9 * haze;
  }
  if (uRig == 4) {                               // LED tubes chasing
    float n = 10.0; vec2 q = uRigRnd.x < 0.6 ? p : p.yx; float ex = uRigRnd.x < 0.6 ? asp.x : asp.y;
    float u = (q.x / ex * 0.5 + 0.5) * n; int id = int(floor(u)); float x = (fract(u) - 0.5) * 2.0 * ex / n;
    float on = seq(id * 7, 4.0, 0.22);
    float gate = smoothstep(0.95, 0.85, abs(q.y) / (0.55 + 0.45 * hash(ivec2(id, 3))));
    return lamp(id) * on * gate * (exp(-x * x / 0.00012) * 2.6 + exp(-abs(x) * 17.0) * 0.40);
  }
  if (uRig == 5) {                               // banks of lamps firing at the audience
    for (int i = 0; i < 6; i++) {
      vec2 o = vec2((float(i % 3) - 1.0) * asp.x * 0.80, i < 3 ? asp.y * 0.88 : -asp.y * 0.88), q = p - o;
      vec2 g = clamp(floor(q / 0.13 + 0.5), vec2(-1.0, 0.0), vec2(1.0, 0.0)); q -= g * 0.13;
      float l = length(q);
      c += lamp(i) * seq(i * 5, 1.0, 0.45) * (exp(-l * l / 0.0012) * 3.0 + exp(-l * 7.0) * 0.50 + 0.05 / (0.06 + abs(q.y) * 22.0) * exp(-abs(q.x) * 2.5));
    }
    return c;
  }
  // a sheet of laser light sweeping over everything
  for (int i = 0; i < 3; i++) {
    vec2 q = rot(aim(i, 4.0) * 1.6) * p;
    float e = q.y - 1.7 * aim(i + 20, 1.0);
    float dots = 0.55 + 0.45 * sin(q.x * 60.0 + uTime * 9.0);
    c += lamp(i) * (exp(-e * e / 0.00004) * 2.4 * dots + exp(-abs(e) * 13.0) * 0.32) * (0.4 + 0.6 * seq(i, 2.0, 0.7));
  }
  return c * haze;
}

void main() {
  asp = uRes / min(uRes.x, uRes.y);
  vec2 p0 = (gl_FragCoord.xy * 2.0 - uRes) / min(uRes.x, uRes.y);
  vec3 col = vec3(0.0);
  float hot = max(uNow.x, uNow.y);
  if (hot > 0.002 || max(uWas.x, uWas.y) > 0.002) {
    // Red, green and blue each take a different share of the way, which also splits the colours
    float j = hash(ivec2(gl_FragCoord.xy) + ivec2(int(uTime * 60.0) * 17, 5));
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 7; i++) {
      float s = (float(i) + j) / 7.0;
      vec2 a = mix(uNow, uWas, s) * (1.0 + 0.10 * (s - 0.5));
      vec3 w = clamp(1.5 - abs(vec3(s * 4.0 - 0.6, s * 4.0 - 2.0, s * 4.0 - 3.4)), 0.0, 1.0);
      col += pic(move(move(p0, uKind.x, a.x, uRnd.xy), uKind.y, a.y, uRnd.zw)) * w;
      sum += w;
    }
    col /= sum;
  } else col = pic(p0);

  float l = max(col.r, max(col.g, col.b));
  float t = sqrt(l / (1.0 + l));
  if (uInk > 0.003) {                            // poster colours: near-black, second, main, highlight
    vec3 k = mix(uBg * 0.5, uB, smoothstep(0.20, 0.34, t));
    k = mix(k, uA * 1.2, smoothstep(0.46, 0.58, t));
    k = mix(k, uC * 1.3, smoothstep(0.76, 0.86, t));
    col = mix(col, k, uInk);
  }
  if (uFlip > 0.003) {                           // a shape in which light and dark change places
    float m, e = 0.012; vec2 q = rot(uFlipRnd.y * 6.28) * p0;
    int f = int(uFlipRnd.x * 5.0);
    if (f == 0) m = smoothstep(-e, e, q.x);
    else if (f == 1) m = smoothstep(e, -e, length(p0) - 0.95 * uFlip);
    else if (f == 2) m = smoothstep(-e, e, sin(q.x * 9.0) * 0.11);
    else if (f == 3) m = smoothstep(-e, e, sin(p0.x * 4.5) * sin(p0.y * 4.5) * 0.2);
    else m = smoothstep(e, -e, abs(q.x) - 0.42 * uFlip);
    vec3 paper = uFlipRnd.y < 0.5 ? uA * 1.1 : uC * 0.85;
    vec3 neg = mix(paper, uBg * 0.3, smoothstep(0.14, 0.52, t));
    col = mix(col, neg, m * smoothstep(0.0, 0.35, uFlip));
  }
  if (uRig > 0 && uLights > 0.003) {
    vec3 b = rig(p0) * uLights;
    // Beams also darken what they do not hit, so they read over a bright scene
    col = col * (1.0 - 0.30 * uLights) + b * (0.75 + 0.9 * min(col, 1.0));
  }
  oCol = vec4(enc(col), 1.0);
}
