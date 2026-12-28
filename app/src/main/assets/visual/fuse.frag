// Two scenes made into one picture.
uniform vec2 uRes;
uniform sampler2D uFrom, uTo;
uniform int uKind;
uniform float uRand, uBeat;
uniform vec3 uGlowCol;
out vec4 oCol;
float hash(ivec2 v) {
  uvec2 q = uvec2(v) * uvec2(1597334677u, 3812015801u);
  uint n = q.x ^ q.y;
  n = (n ^ (n >> 15)) * 2246822519u;
  n = (n ^ (n >> 13)) * 3266489917u;
  return float((n ^ (n >> 16)) >> 8) / 16777216.0;
}
// Which scene a piece shows: it changes its mind on the beat, gliding from one to the other
float turn(ivec2 id, float rate, out float slide) {
  float b = uBeat * rate; int s = int(floor(b)); float f = b - floor(b);
  float a = step(0.5, hash(id + ivec2(s * 13, s * 7))), c = step(0.5, hash(id + ivec2(s * 13 + 13, s * 7 + 7)));
  float g = smoothstep(0.62, 1.0, f);
  slide = (a - c) * sin(g * 3.14159);
  return mix(a, c, g);
}
vec3 dec(vec3 e) { return e * e * 4.0; }
vec3 enc(vec3 c) { return sqrt(clamp(c, 0.0, 4.0) * 0.25); }
float luma(vec3 c) { return dot(c, vec3(0.3, 0.6, 0.1)); }
void main() {
  vec2 uv = gl_FragCoord.xy / uRes, asp = vec2(uRes.x / uRes.y, 1.0);
  float px = 1.0 / min(uRes.x, uRes.y);
  vec3 a = dec(texture(uFrom, uv).rgb), b = dec(texture(uTo, uv).rgb), c;
  if (uKind == 1) {                        // the second scene shows through the bright parts of the first
    float l = sqrt(luma(a) / (1.0 + luma(a)));
    float k = smoothstep(0.30, 0.42, l);
    c = mix(a * 0.6, b * 1.15, k) + uGlowCol * smoothstep(0.05, 0.0, abs(l - 0.36)) * 0.10;
  } else if (uKind == 2) {                 // the first scene seen through glass shaped like the second
    vec2 e = vec2(6.0 * px, 0.0);
    float x = luma(texture(uTo, uv + e.xy / asp).rgb) - luma(texture(uTo, uv - e.xy / asp).rgb);
    float y = luma(texture(uTo, uv + e.yx).rgb) - luma(texture(uTo, uv - e.yx).rgb);
    vec2 g = vec2(x, y); float m = length(g);
    vec2 u = uv + g * 0.34 / asp;
    c = dec(texture(uFrom, 1.0 - abs(1.0 - abs(u))).rgb) * (0.85 + 0.6 * m) + b * 0.10 + uGlowCol * pow(max(0.0, dot(normalize(vec3(-g * 5.0, 1.0)), normalize(vec3(-0.5, 0.6, 0.7)))), 26.0) * m * 0.9;
  } else if (uKind == 3) {                 // a big shape cut out of one, filled with the other
    vec2 p = (uv * 2.0 - 1.0) * uRes / min(uRes.x, uRes.y);
    float t = floor(uRand * 4.0), ang = uRand * 9.0 + 0.10 * uBeat, r = length(p);
    vec2 q = mat2(cos(ang), sin(ang), -sin(ang), cos(ang)) * p;
    float an = mod(atan(q.x, q.y) + 1.0472, 2.0944) - 1.0472;
    float d = t < 1.0 ? r - 0.66 : t < 2.0 ? max(abs(q.x), abs(q.y)) - 0.56 : t < 3.0 ? r * cos(an) - 0.38 : abs(q.y) - 0.36;
    float w = 2.5 * px;
    c = mix(b, a * 0.75, smoothstep(-w, w, d)) + uGlowCol * smoothstep(0.010 + w, 0.010, abs(d)) * 0.9;
  } else if (uKind == 5) {                 // strips of both, trading places on the beat
    bool tall = uRand < 0.5;
    float n = 3.0 + floor(fract(uRand * 97.0) * 7.0), u = (tall ? uv.x : uv.y) * n, sl;
    int id = int(floor(u));
    float k = turn(ivec2(id, 5), 1.0, sl);
    vec2 d = (tall ? vec2(0.0, 1.0) : vec2(1.0, 0.0)) * sl * 0.35;
    vec2 x = 1.0 - abs(1.0 - abs(uv + d));
    a = dec(texture(uFrom, x).rgb); b = dec(texture(uTo, x).rgb);
    float e = min(fract(u), 1.0 - fract(u)) / n * (tall ? uRes.x : uRes.y);
    c = mix(a, b, k) * smoothstep(0.0, 2.0, e);
  } else if (uKind == 6) {                 // a wall of tiles, each switching on its own
    float n = 3.0 + floor(uRand * 4.0), sl;
    vec2 g = uv * asp * n; ivec2 id = ivec2(floor(g));
    float k = turn(id, 2.0, sl), z = 1.0 + 0.5 * abs(sl);
    vec2 x = ((vec2(id) + 0.5) + (fract(g) - 0.5) / z) / (asp * n);
    if (hash(id + 40) < 0.45) x = (x - 0.5) * 0.45 + 0.5;    // some look closer
    c = mix(dec(texture(uFrom, x).rgb), dec(texture(uTo, x).rgb), k);
  } else if (uKind == 7) {                 // rings of both rolling outwards
    vec2 p = (uv * 2.0 - 1.0) * asp; float r = length(p), w = 5.0 + floor(uRand * 5.0);
    float s = sin(r * w - uBeat * 3.14159 * 0.5), k = smoothstep(-0.05, 0.05, s);
    vec2 x = uv - p / max(r, 0.05) / asp * 0.05 * cos(r * w - uBeat * 3.14159 * 0.5);
    x = 1.0 - abs(1.0 - abs(x));
    c = mix(dec(texture(uFrom, x).rgb), dec(texture(uTo, x).rgb), k) + uGlowCol * smoothstep(0.12, 0.0, abs(s)) * 0.35;
  } else {                                 // double exposure
    vec3 x = a / (1.0 + a), y = b / (1.0 + b);
    vec3 s = 1.0 - (1.0 - x) * (1.0 - y * 0.85);
    s = mix(s, abs(x - y) * 1.3, 0.55);
    c = s / max(1.0 - s, 0.08);
  }
  oCol = vec4(enc(c), 1.0);
}
