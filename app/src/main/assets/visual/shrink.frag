// An eighth of the size, averaged properly, for measuring the picture.
uniform vec2 uRes;
uniform sampler2D uTex;
uniform vec2 uStep;      // one pixel of the full picture
out vec4 oCol;
void main() {
  vec2 uv = gl_FragCoord.xy / uRes;
  vec3 s = vec3(0.0);
  for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) { vec3 e = texture(uTex, uv + (vec2(x, y) * 2.0 - 3.0) * uStep).rgb; s += e * e; }
  oCol = vec4(sqrt(s / 16.0), 1.0);
}
