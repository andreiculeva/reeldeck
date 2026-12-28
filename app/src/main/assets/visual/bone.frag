// Bone under club lights. The surface comes from a photograph of a real skull.
in vec3 vPos, vNormal, vOpen;
in vec4 vInfo;
uniform mat3 uTurn;
uniform sampler2D uBone;
uniform vec3 uL0, uL1, uL2, uC0, uC1, uC2, uInside;
uniform vec3 uEye;
out vec4 oCol;

float hash(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }

vec3 bone(vec3 p, vec3 w, float k) { return texture(uBone, p.zy * k).rgb * w.x + texture(uBone, p.xz * k + 0.37).rgb * w.y + texture(uBone, p.xy * k + 0.71).rgb * w.z; }

float spec(vec3 n, vec3 l, vec3 v, float r) {
  vec3 h = normalize(l + v);
  float nl = max(dot(n, l), 0.0), nv = max(dot(n, v), 0.05), nh = max(dot(n, h), 0.0), a = r * r;
  float d = nh * nh * (a * a - 1.0) + 1.0;
  float f = 0.04 + 0.96 * pow(1.0 - max(dot(h, v), 0.0), 5.0);
  return nl * f * a * a / (3.1416 * d * d) / (4.0 * mix(nl * nv, 1.0, a * 0.5) + 0.05);
}

void main() {
  vec3 n = normalize(vNormal), v = normalize(uEye - vPos);
  vec3 w = pow(abs(n), vec3(4.0)); w /= w.x + w.y + w.z;
  float tooth = smoothstep(0.35, 0.75, vInfo.z), dirt = vInfo.y, amb = vInfo.x;
  vec3 a = bone(vPos, w, 1.05), b = bone(vPos + 3.1, w, 3.3);
  float g = dot(a, vec3(0.33)) * 1.25 + dot(b, vec3(0.33)) * 0.75;      // about 1

  // Fine pits and scratches tilt the surface
  float amt = 0.32 * (1.0 - 0.8 * tooth);
  vec3 dx = dFdx(vPos), dy = dFdy(vPos), r1 = cross(dy, n), r2 = cross(n, dx);
  float det = dot(dx, r1), hx = dFdx(g), hy = dFdy(g);
  n = normalize(n - clamp((r1 * hx + r2 * hy) / (abs(det) + 1e-9) * sign(det) * 0.012, -amt, amt));

  // Old bone: ivory, browner in the hollows and seams, chalkier on the ridges
  vec3 al = vec3(0.70, 0.60, 0.455) * pow(clamp(a * 2.0, 0.0, 2.0), vec3(1.5)) * mix(0.8, 1.2, g * 0.5);
  float stain = smoothstep(-0.05, 0.9, dirt + 0.55 * (1.0 - g)) ;
  al = mix(al, al * vec3(0.42, 0.27, 0.15), stain * 0.85);
  al = mix(al, vec3(0.80, 0.74, 0.62), 0.45 * smoothstep(0.1, 0.9, -dirt) * (1.0 - tooth));
  vec3 enamel = mix(vec3(0.80, 0.74, 0.60), vec3(0.46, 0.30, 0.14), smoothstep(0.0, 0.8, dirt));
  al = mix(al, enamel * (0.85 + 0.15 * g), tooth);
  float rough = mix(0.52 + 0.12 * (g - 1.0), 0.24, tooth);

  vec3 c = vec3(0.0);
  vec3 L[3] = vec3[3](uL0, uL1, uL2), C[3] = vec3[3](uC0, uC1, uC2);
  for (int i = 0; i < 3; i++) {
    float o = smoothstep(0.12, 0.88, vOpen[i]), nl = dot(n, L[i]);
    // Light bleeds a little past the shadow line inside bone, and comes out warmer
    vec3 soft = clamp((nl + vec3(0.14, 0.06, 0.03)) / vec3(1.14, 1.06, 1.03), 0.0, 1.0);
    c += C[i] * o * (al * soft + spec(n, L[i], v, rough) * 0.9);
  }
  // What little light the room throws back, and a glow from inside the head
  c += al * (uC0 + uC1 + uC2) * 0.022 * amb * amb;
  float deep = smoothstep(0.55, 0.12, amb);
  c += al * uInside * deep * smoothstep(-0.2, 0.5, vPos.z) ;
  c = sqrt(clamp(c, 0.0, 4.0) * 0.25) + (hash(gl_FragCoord.xy) - 0.5) / 255.0;
  oCol = vec4(c, 1.0);
}
