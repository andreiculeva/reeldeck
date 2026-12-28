// Two pixels of facts about the picture. First: how dark its darks are, how light its lights
// are, and the middle, as lightness. Second: how much its colours differ from one another.
uniform vec2 uRes;
uniform sampler2D uTex;
out vec4 oCol;
const int BINS = 24;
void main() {
  float h[BINS];
  for (int i = 0; i < BINS; i++) h[i] = 0.0;
  vec3 sum = vec3(0.0), sq = vec3(0.0); float weight = 0.0;
  for (int y = 0; y < 14; y++) for (int x = 0; x < 20; x++) {
    vec3 e = texture(uTex, (vec2(x, y) + 0.5) / vec2(20.0, 14.0)).rgb, c = e * e * 4.0;
    float g = clamp(pow(dot(c, vec3(0.25, 0.62, 0.13)), 0.4), 0.0, 1.6) / 1.6 * float(BINS - 1);
    int i = int(g); float f = g - float(i);
    h[i] += 1.0 - f; h[min(i + 1, BINS - 1)] += f;
    float m = max(c.r, max(c.g, c.b));
    vec3 u = c / (m + 0.02); sum += u * m / (m + 0.1); sq += u * u * m / (m + 0.1); weight += m / (m + 0.1);
  }
  if (gl_FragCoord.x > 1.0) {
    vec3 mean = sum / (weight + 1e-3), v = max(sq / (weight + 1e-3) - mean * mean, 0.0);
    oCol = vec4(sqrt(v.r + v.g + v.b) * 0.7, 0.0, 0.0, 1.0);
    return;
  }
  vec3 at = vec3(0.08, 0.50, 0.975) * 280.0, r = vec3(0.0);
  float run = 0.0;
  for (int i = 0; i < BINS; i++) {
    for (int k = 0; k < 3; k++) if (run < at[k] && run + h[i] >= at[k]) r[k] = (float(i) - 0.5 + (at[k] - run) / max(h[i], 1e-4)) / float(BINS - 1);
    run += h[i];
  }
  oCol = vec4(clamp(r, 0.0, 1.0), 1.0);
}
