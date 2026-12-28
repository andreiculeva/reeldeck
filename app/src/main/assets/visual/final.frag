// Everything that happens to the finished picture: glitches, glow, text, flash and grain.
uniform vec2 uRes;
uniform sampler2D uImg, uBloomA, uBloomB, uText;
uniform float uContrast;
uniform float uGlitch, uGlow, uFlash, uGrain, uTime, uBeat, uKick, uHasText;
uniform vec4 uTextBox;   // centre and half size, in uv
uniform float uTextAmt;
uniform int uCode[20];   // glyphs of the time code, -1 for none
uniform vec3 uC;
out vec4 oCol;
const float PI = 3.14159265;

float hash(ivec2 v) {
  uvec2 q = uvec2(v) * uvec2(1597334677u, 3812015801u);
  uint n = q.x ^ q.y;
  n = (n ^ (n >> 15)) * 2246822519u;
  n = (n ^ (n >> 13)) * 3266489917u;
  return float((n ^ (n >> 16)) >> 8) / 16777216.0;
}
vec3 dec(vec3 e) { return e * e * 4.0; }

// 5 by 7 pixel glyphs: 0-9 : . B P M
int glyphRow(int g, int row) {
  // Rows from top to bottom, five bits each, leftmost pixel in the highest bit
  const int F[105] = int[105](
    14,17,19,21,25,17,14,  4,12,4,4,4,4,14,  14,17,1,2,4,8,31,  31,2,4,2,1,17,14,
    2,6,10,18,31,2,2,  31,16,30,1,1,17,14,  6,8,16,30,17,17,14,  31,1,2,4,8,8,8,
    14,17,17,14,17,17,14,  14,17,17,15,1,2,12,  0,4,4,0,4,4,0,  0,0,0,0,0,12,12,
    30,17,17,30,17,17,30,  30,17,17,30,16,16,16,  17,27,21,21,17,17,17);
  return F[g * 7 + row];
}
float timecode(vec2 frag) {
  float s = max(1.0, floor(min(uRes.x, uRes.y) / 260.0));
  vec2 o = vec2(1.0) * floor(min(uRes.x, uRes.y) * 0.055);
  vec2 q = floor((frag - o) / s);
  if (q.y < 0.0 || q.y > 6.0 || q.x < 0.0) return 0.0;
  int i = int(q.x) / 6, x = int(q.x) - i * 6;
  if (i > 19 || x > 4) return 0.0;
  int g = uCode[i];
  if (g < 0 || g > 14) return 0.0;
  return float((glyphRow(g, 6 - int(q.y)) >> (4 - x)) & 1);
}

void main() {
  vec2 frag = gl_FragCoord.xy;
  vec2 uv = frag / uRes;
  float g = uGlitch;
  float split = 0.0;

  if (g > 0.01) {
    // Every glitch swells and fades inside its own time slot, so none of them pops in or out.
    // Rows sliding sideways, in three sizes
    for (int k = 0; k < 3; k++) {
      float slot = uTime * (k == 0 ? 2.3 : k == 1 ? 3.4 : 4.6) + float(k) * 0.37;
      int tick = int(floor(slot));
      float env = sin(PI * fract(slot)); env *= env;
      float rows = k == 0 ? 7.0 : k == 1 ? 21.0 : 70.0;
      int id = int(floor(uv.y * rows + hash(ivec2(tick, k)) * rows));
      if (hash(ivec2(id, tick + k * 77)) < g * (k == 0 ? 0.36 : 0.42)) {
        float amt = (hash(ivec2(id + 9, tick + k * 31)) - 0.5) * env;
        uv.x += amt * g * (k == 0 ? 0.50 : k == 1 ? 0.26 : 0.08);
        split += abs(amt) * g * 0.025;
      }
    }
    // Blocks that slip out of place and back
    float slotB = uTime * 2.7;
    int tb = int(floor(slotB));
    float envB = sin(PI * fract(slotB)); envB *= envB;
    vec2 cells = vec2(9.0, 9.0 * uRes.y / uRes.x) * 1.4;
    ivec2 b = ivec2(floor(uv * cells + hash(ivec2(tb, 5)) * 9.0));
    if (hash(b + ivec2(tb * 13, 7)) < g * g * 0.30) uv += (vec2(hash(b + 3), hash(b + 8)) - 0.5) * 0.45 * g * envB;
    // Columns that catch on one row and stretch it downward
    float slotC = uTime * 1.9 + 0.5;
    int tc = int(floor(slotC));
    float envC = sin(PI * fract(slotC));
    int col = int(floor(uv.x * 110.0));
    int group = col / 9;
    if (hash(ivec2(group, tc + 200)) < g * 0.34) {
      float top = hash(ivec2(col, tc + 300)) * 0.35 + 0.3 + 0.4 * hash(ivec2(group, 9));
      if (uv.y < top) uv.y = mix(uv.y, top, 0.94 * envC);
    }
    uv = abs(uv); uv = 1.0 - abs(1.0 - uv);
  }

  vec2 c = uv - 0.5;
  vec2 ca = c * dot(c, c) * (0.010 + 0.03 * g + 0.012 * uKick) + vec2(split, 0.0);
  vec3 col = vec3(dec(texture(uImg, uv + ca).rgb).r, dec(texture(uImg, uv).rgb).g, dec(texture(uImg, uv - ca).rgb).b);

  vec3 glow = dec(texture(uBloomA, uv).rgb) * 0.75 + dec(texture(uBloomB, uv).rgb) * 1.05;
  // Large bright areas are pulled down around their detail and glow less, so nothing washes out
  float wide = dot(dec(texture(uBloomB, uv).rgb), vec3(0.25, 0.62, 0.13));
  float here = dot(col, vec3(0.25, 0.62, 0.13));
  col *= max(0.0, here - 0.62 * uContrast * min(wide, here * 1.2)) / (here + 1e-5);
  col += glow * uGlow / (1.0 + 2.2 * uContrast * wide);

  if (uHasText > 0.5) {
    vec2 q = (uv - uTextBox.xy) / uTextBox.zw * 0.5 + 0.5;
    if (all(greaterThan(q, vec2(0.0))) && all(lessThan(q, vec2(1.0)))) {
      float m = texture(uText, vec2(q.x, 1.0 - q.y)).a;
      // Light over dark, shade over light, so it always reads without shouting
      float l = max(col.r, max(col.g, col.b));
      col = mix(col, mix(uC * 0.9 + col * 0.2, col * 0.25, smoothstep(0.45, 1.1, l)), m * uTextAmt);
    }
  }

  // Flash as overexposure rather than a white veil, so blacks stay black until it is strong
  float fl = clamp(uFlash, 0.0, 1.0);
  float lit = smoothstep(0.10, 0.60, max(col.r, max(col.g, col.b)));   // what is dark stays dark
  col += lit * fl * (col * 4.0 + uC * fl * 0.9);

  vec2 v = frag / uRes - 0.5;
  col *= 1.0 - 0.42 * smoothstep(0.15, 0.75, dot(v, v) * 1.6);

  // Contrast: blacks go down, lights go up, colours come forward
  float y0 = dot(col, vec3(0.25, 0.62, 0.13));
  float y1 = y0 * mix(1.0, 0.18 + 1.25 * smoothstep(0.0, 0.42, y0), uContrast);
  col = max(vec3(0.0), y1 + (col * (y1 / (y0 + 1e-5)) - y1) * (1.0 + 0.60 * uContrast));

  // Soft shoulder that keeps the hue, then lets very bright light go white
  float m = max(col.r, max(col.g, col.b)) + 1e-5;
  float k = m < 0.65 ? m : 0.65 + 0.35 * (1.0 - exp(-(m - 0.65) / 0.35));
  col = mix(col * (k / m), vec3(k), smoothstep(1.3, 5.0, m) * 0.6);
  col = mix(col * 12.92, 1.055 * pow(max(col, 0.0), vec3(1.0 / 2.4)) - 0.055, step(0.0031308, col));

  // Grain sized to the picture, not to the pixel, so it survives video compression
  float gs = max(1.0, min(uRes.x, uRes.y) / 620.0);
  ivec2 gp = ivec2(frag / gs);
  int gt = int(floor(uTime * 24.0)) * 131;
  float n = hash(gp + ivec2(gt, gt * 3)) + hash(gp + ivec2(gt + 37, gt)) - 1.0;
  float lum = dot(col, vec3(0.3, 0.6, 0.1));
  col += n * uGrain * 0.12 * (0.35 + 0.65 * (1.0 - lum));

  if (uCode[0] >= 0) {
    float s = max(1.0, floor(min(uRes.x, uRes.y) / 260.0));
    float shade = timecode(frag + vec2(-s, s));
    col = mix(col, vec3(0.0), shade * 0.7);
    col = mix(col, vec3(0.93, 0.95, 0.93), timecode(frag));
  }
  oCol = vec4(col, 1.0);
}
