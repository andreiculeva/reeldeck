// Shared by every scene. Scenes return linear light, 0 to about 4.
// Coordinates: p is centred, and the short side of the frame spans -1 to 1.
uniform vec2 uRes;
uniform float uT;        // beats since this scene was cut in
uniform float uBeat;     // beats since the start of the track
uniform float uTravel;   // distance covered, pushed forward by kicks
uniform float uKick, uBass, uMid, uHigh, uHat, uEnergy, uBuild, uDrop;
uniform float uZoom;
uniform vec2 uShake;
uniform vec4 uSeed;      // four random numbers, new for every cut
uniform vec3 uBg, uA, uB, uC; // background, main, second, highlight
out vec4 oCol;

// GLSL leaves smoothstep undefined when the first edge is larger. The scenes use that order a lot,
// so spell it out: this version works both ways on every chip.
float ease_(float a, float b, float x) { float w = b - a; if (abs(w) < 1e-7) return x < a ? 0.0 : 1.0; float t = clamp((x - a) / w, 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }
#define smoothstep ease_

const float PI = 3.14159265;

float hash(ivec2 v) {
  uvec2 q = uvec2(v) * uvec2(1597334677u, 3812015801u);
  uint n = q.x ^ q.y;
  n = (n ^ (n >> 15)) * 2246822519u;
  n = (n ^ (n >> 13)) * 3266489917u;
  return float((n ^ (n >> 16)) >> 8) / 16777216.0;
}
float hash(vec2 v) { return hash(ivec2(floor(v))); }
float hash(float v) { return hash(ivec2(int(floor(v)), 7)); }

float noise(vec2 p) {
  vec2 i = floor(p), f = p - i;
  f = f * f * (3.0 - 2.0 * f);
  ivec2 k = ivec2(i);
  return mix(mix(hash(k), hash(k + ivec2(1, 0)), f.x),
             mix(hash(k + ivec2(0, 1)), hash(k + ivec2(1, 1)), f.x), f.y);
}
mat2 rot(float a) { float c = cos(a), s = sin(a); return mat2(c, s, -s, c); }

// Counts beats in smooth strides: rests, then glides to the next number, fastest right on the beat
float stepBeat(float every) {
  float len = 0.62 * pow(every, 0.8);            // length of the glide, in beats
  float b = (uBeat + len * 0.5) / every;
  return floor(b) + smoothstep(0.0, 1.0, fract(b) * every / len);
}
// Progress of a change that starts on the beat
float glide(float f) { return smoothstep(0.0, 0.55, f); }
// A hit that rises quickly instead of instantly, then fades at the given rate
float pulse(float f, float rate) { return smoothstep(0.0, 0.16, f) * exp(-rate * f) * (1.0 + 0.1 * rate); }

// The same easing for any clock, for things that move on their own rhythm
float stride(float x) { return floor(x) + smoothstep(0.0, 1.0, fract(x) * 1.7); }

float hash(ivec3 v) { return hash(ivec2(v.x + v.z * 1619, v.y + v.z * 31337)); }
float noise(vec3 p) {
  vec3 i = floor(p), f = p - i;
  f = f * f * (3.0 - 2.0 * f);
  ivec3 k = ivec3(i);
  float a = mix(mix(hash(k), hash(k + ivec3(1, 0, 0)), f.x), mix(hash(k + ivec3(0, 1, 0)), hash(k + ivec3(1, 1, 0)), f.x), f.y);
  float b = mix(mix(hash(k + ivec3(0, 0, 1)), hash(k + ivec3(1, 0, 1)), f.x), mix(hash(k + ivec3(0, 1, 1)), hash(k + ivec3(1, 1, 1)), f.x), f.y);
  return mix(a, b, f.z);
}
float fbm(vec2 p) {
  float v = 0.0, a = 0.5;
  for (int i = 0; i < 5; i++) { v += a * noise(p); p = mat2(1.6, 1.2, -1.2, 1.6) * p + 3.1; a *= 0.5; }
  return v;
}

float smin(float a, float b, float k) { float h = max(k - abs(a - b), 0.0) / k; return min(a, b) - h * h * k * 0.25; }
float seg(vec2 p, vec2 a, vec2 b) { vec2 d = b - a; return length(p - a - d * clamp(dot(p - a, d) / dot(d, d), 0.0, 1.0)); }
float seg(vec3 p, vec3 a, vec3 b) { vec3 d = b - a; return length(p - a - d * clamp(dot(p - a, d) / dot(d, d), 0.0, 1.0)); }
float box(vec2 p, vec2 b) { vec2 d = abs(p) - b; return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0); }
float box(vec3 p, vec3 b) { vec3 d = abs(p) - b; return length(max(d, 0.0)) + min(max(d.x, max(d.y, d.z)), 0.0); }

// Pixel size at the centre of the frame, for clean edges
float pix() { return 2.0 / min(uRes.x, uRes.y); }
float fillIn(float d) { return smoothstep(pix(), -pix(), d); }
float inkIn(float d, float w) { return smoothstep(w + pix(), w - pix(), abs(d)); }
// Palette as a ramp: background, second, main, highlight
vec3 ramp(float x) {
  x = clamp(x, 0.0, 1.0) * 3.0;
  return x < 1.0 ? mix(uBg, uB, x) : x < 2.0 ? mix(uB, uA, x - 1.0) : mix(uA, uC, x - 2.0);
}

vec3 enc(vec3 c) { return sqrt(clamp(c, 0.0, 4.0) * 0.25); }

vec3 scene(vec2 p);

// ---- Treatments: the same scene can be framed and printed in many ways ---------------------
uniform int uLens;   // how space is bent before the scene is drawn
uniform int uTone;   // how the finished colours are printed
uniform vec2 uLensSeed;

vec2 lens(vec2 p, vec2 full, out float shade) {
  shade = 1.0;
  float a = uLensSeed.x, b = uLensSeed.y, px = pix();
  if (uLens == 1) {                       // mirror
    p = rot(floor(a * 4.0) * PI * 0.25) * p;
    p.x = abs(p.x) - 0.35 * b;
  } else if (uLens == 2) {                // four-way mirror
    p = abs(p) - vec2(0.45, 0.35) * (0.4 + 0.6 * b);
  } else if (uLens == 3) {                // kaleidoscope
    float n = 3.0 + floor(a * 6.0), s = PI / n, r = length(p);
    float t = atan(p.y, p.x) + 0.08 * uTravel * (b - 0.5);
    t = abs(mod(t, 2.0 * s) - s);
    p = r * vec2(cos(t), sin(t)) - vec2(0.55 * b, 0.12);
  } else if (uLens == 4) {                // wall of screens
    float n = 1.0 + floor(a * 2.0) * 0.5;
    vec2 g = p * n + vec2(0.0, 0.5 + floor(b * 2.0) * 0.5);
    vec2 id = floor(g * 0.5 + 0.5);
    vec2 q = g - id * 2.0;
    float edge = max(abs(q.x), abs(q.y));
    shade = smoothstep(0.96, 0.96 - 2.0 * px * n, edge);
    float h = hash(id + 60.0);
    p = q * (0.75 + 0.7 * h) * (h < 0.5 ? vec2(1.0) : vec2(-1.0, 1.0)) + (vec2(h, hash(id + 90.0)) - 0.5) * 0.5;
  } else if (uLens == 5) {                // tall or wide panels, each with its own crop
    bool wide = full.x >= full.y;
    float n = 3.0 + floor(a * 3.0);
    float u = wide ? p.x / full.x : p.y / full.y;
    float k = (u * 0.5 + 0.5) * n, id = floor(k), f = fract(k);
    shade = smoothstep(0.0, px * n, min(f, 1.0 - f) - 0.012);
    float h = hash(vec2(id, floor(b * 90.0)));
    p = rot((h - 0.5) * 0.9) * p * (0.55 + 0.8 * hash(vec2(id, 7.0)));
    p += (vec2(h, hash(vec2(id, 21.0))) - 0.5) * 0.9;
  } else if (uLens == 6) {                // fisheye
    float r = length(p);
    p *= (0.55 + 0.38 * r * r * (0.6 + 0.6 * b));
  } else if (uLens == 7) {                // wrapped into a tunnel
    float r = length(p) + 1e-3, n = 1.0 + floor(a * 2.0);
    vec2 q = vec2(atan(p.y, p.x) / PI * n * 1.6, 0.55 / r + uTravel * 0.12);
    q.x = abs(mod(q.x + 1.6, 3.2) - 1.6) - 0.8;
    q.y = abs(mod(q.y, 3.0) - 1.5) - 0.75;
    p = q * 1.25;
    shade = smoothstep(0.02, 0.35, r);
  } else if (uLens == 8) {                // tight crop
    p = rot((a - 0.5) * 1.6) * p * (0.38 + 0.2 * b) + (uLensSeed - 0.5) * 0.7;
  } else if (uLens == 9) {                // big pixels
    float n = 11.0 + floor(a * 14.0);
    vec2 q = fract(p * n) - 0.5;
    p = (floor(p * n) + 0.5) / n;
    shade = b < 0.5 ? smoothstep(0.47, 0.47 - 2.0 * px * n, max(abs(q.x), abs(q.y))) : smoothstep(0.46, 0.46 - 2.0 * px * n, length(q));
  } else if (uLens == 10) {               // pictures inside pictures
    float k = 1.9, z = fract(uTravel * 0.10 * (b < 0.5 ? 1.0 : -1.0));
    vec2 q = rot((a - 0.5) * 0.35 * length(p)) * p;
    float m = max(abs(q.x) / full.x, abs(q.y) / full.y) * 1.04;
    float lv = floor(log(max(m, 1e-4)) / log(k) + z);
    float s = pow(k, lv - z + 1.0);
    p = q / s * 1.04;
    float edge = max(abs(p.x) / full.x, abs(p.y) / full.y);
    shade = smoothstep(1.0, 1.0 - 3.0 * px / s, edge) * smoothstep(0.004, 0.05, m);
    if (mod(lv, 2.0) == 0.0) p.x = -p.x;
    p *= 1.0;
  } else if (uLens == 11) {               // porthole
    float r = length(p), R = 0.80 + 0.06 * uKick;
    shade = smoothstep(R, R - 2.0 * px, r) + 0.7 * smoothstep(0.006 + px, 0.006 - px, abs(r - R - 0.05));
    p *= 1.0 + 0.45 * smoothstep(0.4, 1.0, r / R);
  } else if (uLens == 12) {               // shifted diagonal bands
    vec2 q = rot((a - 0.5) * 2.4) * p;
    float n = 3.0 + floor(b * 5.0), id = floor(q.y * n);
    q.x += (hash(vec2(id, 4.0)) - 0.5) * 0.7 + 0.45 * sin(uTravel * 0.12 + id * 1.3);
    p = rot(-(a - 0.5) * 2.4) * q;
  }
  return p;
}

float luma(vec3 c) { return dot(c, vec3(0.3, 0.59, 0.11)); }

vec3 tone(vec3 c, vec2 frag) {
  if (uTone == 0) return c;
  vec3 d = c / (1.0 + c);                 // 0..1
  float l = sqrt(max(d.r, max(d.g, d.b)) * 0.6 + luma(d) * 0.4);
  float unit = min(uRes.x, uRes.y);
  float w = fwidth(l) + 1e-4;
  if (uTone == 1) {                       // flat print in the palette's own inks
    vec3 o = mix(uBg, uB * 0.8, smoothstep(0.24 - w, 0.24 + w, l));
    o = mix(o, uA, smoothstep(0.46 - w, 0.46 + w, l));
    return mix(o, uC, smoothstep(0.74 - w, 0.74 + w, l));
  }
  if (uTone == 2) {                       // outlines only
    float e = clamp(fwidth(l) * unit * 0.022 - 0.06, 0.0, 1.0);
    return uBg + mix(uA, uC, smoothstep(0.3, 0.9, l)) * e * 1.7;
  }
  if (uTone == 3) {                       // halftone
    vec2 g = rot(0.6) * frag / unit * 62.0;
    float r = length(fract(g) - 0.5);
    float k = smoothstep(0.045, -0.045, r - l * 0.74);
    return mix(uBg, mix(uA, uC, smoothstep(0.45, 0.95, l)) * 1.15, k);
  }
  if (uTone == 4) {                       // engraving
    float y = (rot(0.35) * frag / unit).y * 78.0;
    float t = abs(fract(y) - 0.5) * 2.0;
    return mix(uBg, mix(uB, uA, smoothstep(0.35, 0.7, l)) * (0.7 + 0.5 * l), smoothstep(-0.12, 0.12, l * 1.05 - t));
  }
  if (uTone == 5) { l = smoothstep(0.10, 1.0, l); return ramp(l) * (0.5 + 0.9 * l); }   // heat map
  if (uTone == 6) {                       // negative on a light ground
    vec3 paper = mix(uC, uA, 0.12) * 0.80;
    vec3 ink = mix(uBg, uA * 0.55, smoothstep(0.55, 0.95, l));
    return mix(paper, ink, smoothstep(0.10, 0.62, l));
  }
  // One-bit dither
  ivec2 q = ivec2(frag / max(1.0, floor(unit / 240.0))) & 3;
  const int M[16] = int[16](0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5);
  float th = (float(M[q.y * 4 + q.x]) + 0.5) / 16.0;
  return mix(uBg, mix(uA, uC, 0.25), step(th, l * 1.05));
}

void main() {
  vec2 full = uRes / min(uRes.x, uRes.y);
  vec2 p = (gl_FragCoord.xy * 2.0 - uRes) / min(uRes.x, uRes.y);
  p = p / uZoom + uShake;
  // Every shot drifts a little, so nothing ever sits still
  p = rot((uSeed.w - 0.5) * 0.012 * uT) * p * (1.0 - 0.006 * uT * (uSeed.z - 0.35));
  float shade;
  p = lens(p, full, shade);
  vec3 c = scene(p) * shade;
  c = tone(clamp(c, 0.0, 32.0), gl_FragCoord.xy);
  oCol = vec4(enc(c), 1.0);
}
