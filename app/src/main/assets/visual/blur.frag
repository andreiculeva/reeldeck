uniform sampler2D uTex;
uniform vec2 uStep;       // one texel along the blur direction
uniform vec2 uRes;
uniform float uThreshold; // above zero: keep only the bright part
out vec4 oCol;
vec3 dec(vec3 e) { return e * e * 4.0; }
vec3 enc(vec3 c) { return sqrt(clamp(c, 0.0, 4.0) * 0.25); }
vec3 take(vec2 uv) {
  vec3 c = dec(texture(uTex, uv).rgb);
  if (uThreshold > 0.0) { float m = max(c.r, max(c.g, c.b)); c *= smoothstep(uThreshold * 0.35, uThreshold * 1.8, m); }
  return c;
}
void main() {
  vec2 uv = gl_FragCoord.xy / uRes;
  vec3 c = take(uv) * 0.1964;
  c += (take(uv + uStep * 1.411) + take(uv - uStep * 1.411)) * 0.2969;
  c += (take(uv + uStep * 3.294) + take(uv - uStep * 3.294)) * 0.0945;
  c += (take(uv + uStep * 5.176) + take(uv - uStep * 5.176)) * 0.0104;
  oCol = vec4(enc(c), 1.0);
}
