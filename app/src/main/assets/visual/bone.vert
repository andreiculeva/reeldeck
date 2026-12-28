// The skull is a mesh, unlike everything else in the app. Shadows are baked: each point stores
// which directions are open to the light, as nine spherical harmonics.
layout(location = 0) in vec4 aPos;      // w: 1 on the lower jaw
layout(location = 1) in vec4 aNormal;   // w: hollows positive, ridges negative
layout(location = 2) in vec4 aS0;
layout(location = 3) in vec4 aS1;
layout(location = 4) in vec4 aS2;       // last harmonic, ambient light, tooth
uniform mat3 uTurn;
uniform float uJaw, uScale;
uniform vec3 uHinge, uL0, uL1, uL2;     // lights in the skull's own space
out vec3 vPos, vNormal, vOpen;
out vec4 vInfo;

float open_(vec3 d) {
  float v = 0.282095 * aS0.x + 0.488603 * (d.y * aS0.y + d.z * aS0.z + d.x * aS0.w)
    + 1.092548 * (d.x * d.y * aS1.x + d.y * d.z * aS1.y + d.x * d.z * aS1.w)
    + 0.315392 * (3.0 * d.z * d.z - 1.0) * aS1.z + 0.546274 * (d.x * d.x - d.y * d.y) * aS2.x;
  return clamp(v * 3.6, 0.0, 1.0);
}

void main() {
  vec3 p = aPos.xyz, n = aNormal.xyz;
  float a = -uJaw * aPos.w, c = cos(a), s = sin(a);
  p -= uHinge;
  p.yz = vec2(c * p.y + s * p.z, c * p.z - s * p.y);
  n.yz = vec2(c * n.y + s * n.z, c * n.z - s * n.y);
  p += uHinge;
  vPos = aPos.xyz;
  vNormal = n;
  vOpen = vec3(open_(uL0), open_(uL1), open_(uL2));
  vInfo = vec4(aS2.y, aNormal.w, aS2.z, p.z);
  vec3 q = uTurn * p;
  float w = 1.0 - q.z / 4.4;            // camera a little over two skull heights away
  gl_Position = vec4(q.xy * uScale, -q.z * 0.4 * w, w);
}
