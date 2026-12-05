#version 150

uniform sampler2D Sampler0;   // scene color copy
uniform sampler2D Sampler1;   // scene depth copy
uniform sampler2D Sampler2;   // depth before the film actors were drawn
uniform sampler2D Sampler3;   // depth after

uniform mat4 InvProj;
uniform mat4 CamRot;
uniform vec4 P0; // time(ticks), progress 0..1, amount, aspect
uniform vec4 P1; // mode, threshold, worldMix, distort
uniform vec4 P2; // actorRadius, actorHeight, aura, auraWidth(cm)
uniform vec4 P3; // starCount, starSize, starSeed, starRate(changes/sec)
uniform vec4 P4; // speedLines, shockwave, inkBurst, flash
uniform vec4 P5; // centerX, centerY, grain, posterize
uniform vec4 P6; // shape, scale, speed, density
uniform vec4 P7; // glow, rotation(rad), fill, -
uniform vec4 P8; // shaderPack(1 = no usable depth), real character mask available, mask texel w, texel h
uniform vec4 ColS1;
uniform vec4 ColS2;
uniform vec4 ColBg;
uniform vec4 ColInk;
uniform vec4 ColInk2;
uniform vec4 ColAccent;
uniform vec4 ColStar;
uniform vec4 Actor0;
uniform vec4 Actor1;
uniform vec4 Actor2;
uniform vec4 Actor3;
uniform vec4 Actor4;
uniform vec4 Actor5;

in vec2 uv;
out vec4 fragColor;

float hash11(float x) { return fract(sin(x * 127.1 + 311.7) * 43758.5453); }
float hash21(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21(i), hash21(i + vec2(1, 0)), f.x),
               mix(hash21(i + vec2(0, 1)), hash21(i + vec2(1, 1)), f.x), f.y);
}
float vnoise3(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(mix(hash21(i.xy + i.z * 17.0), hash21(i.xy + vec2(1, 0) + i.z * 17.0), f.x),
                  mix(hash21(i.xy + vec2(0, 1) + i.z * 17.0), hash21(i.xy + vec2(1, 1) + i.z * 17.0), f.x), f.y);
    float b = mix(mix(hash21(i.xy + (i.z + 1.0) * 17.0), hash21(i.xy + vec2(1, 0) + (i.z + 1.0) * 17.0), f.x),
                  mix(hash21(i.xy + vec2(0, 1) + (i.z + 1.0) * 17.0), hash21(i.xy + vec2(1, 1) + (i.z + 1.0) * 17.0), f.x), f.y);
    return mix(a, b, f.z);
}

// signed distance to a vertical capsule-ish body (feet at a, height H)
float bodyDist(vec3 wp, vec4 act, float R, float H) {
    if (act.w < 0.5) return 100.0;
    vec3 a = act.xyz;
    float h = clamp((wp.y - a.y) / H, 0.0, 1.0);
    vec3 c = vec3(a.x, a.y + h * H, a.z);
    float rad = R * (0.80 + 0.20 * sin(h * 3.14159));
    return length(wp - c) - rad;
}

// ray (from camera) vs capsule: returns (edge distance, distance along ray); robust at long range
vec2 rayBody(vec3 d, vec4 act, float R, float H, float sceneDist, float band) {
    if (act.w < 0.5) return vec2(100.0, 0.0);
    vec3 A = act.xyz, v = vec3(0.0, H, 0.0), w0 = -A;
    float b = dot(d, v), c = H * H, dd = dot(d, w0), e = dot(v, w0);
    float D = c - b * b;
    float t = D > 1e-6 ? clamp((e - b * dd) / D, 0.0, 1.0) : 0.5;
    float s = max(b * t - dd, 0.0);
    float rad = R * (0.80 + 0.20 * sin(t * 3.14159));
    rad = max(rad, s * 0.0045);                       // never thinner than a few pixels
    float dist = length(s * d - (A + t * v)) - rad;
    if (band > 0.0 && abs(sceneDist - s) > band + s * 0.03) dist = 100.0;
    if (sceneDist < s - R * 1.5 - s * 0.03) dist = 100.0;   // hidden behind geometry
    return vec2(dist, s);
}

// narrow vertical band around the character axis without end caps: fills holes in head / torso / legs
float rayCore(vec3 d, vec4 act, float Rr, float H) {
    if (act.w < 0.5) return 100.0;
    vec3 A = act.xyz, v = vec3(0.0, H, 0.0), w0 = -A;
    float b = dot(d, v), c = H * H, dd = dot(d, w0), e = dot(v, w0);
    float D = c - b * b;
    if (D < 1e-6) return 100.0;
    float t = (e - b * dd) / D;
    if (t < 0.02 || t > 0.98) return 100.0;
    float s = max(b * t - dd, 0.0);
    return length(s * d - (A + t * v)) - Rr;
}

// distance from a surface point to the character cylinder (ground excluded) - used by the "real character" mode
float cylDist(vec3 wp, vec4 act, float Rc, float H) {
    if (act.w < 0.5) return 100.0;
    float dh = length(wp.xz - act.xz) - Rc;
    // height is trimmed from below: a shorter height removes the feet, never the head
    float top = max(H, 2.0) + 0.1;
    float bot = max(0.03, 2.0 - H);
    float dy = max(act.y + bot - wp.y, wp.y - (act.y + top));
    return max(dh, dy);
}

const float TAU = 6.2831853;

vec2 rot2(vec2 v, float a) {
    float c = cos(a), s = sin(a);
    return vec2(c * v.x - s * v.y, s * v.x + c * v.y);
}

// 4-point sparkle, d in screen units, sz = size
float sparkle(vec2 d, float sz) {
    d /= max(sz, 1e-4);
    float core = exp(-dot(d, d) * 3.0);
    float arms = exp(-abs(d.x) * 1.2 - abs(d.y) * 9.0) + exp(-abs(d.y) * 1.2 - abs(d.x) * 9.0);
    return core + 0.8 * arms;
}

// 1: glittering starburst zoom
vec3 shStarburst(vec2 q, float t, float grow, float sc, float spd, float dens, float seed) {
    float a = atan(q.y, q.x), r = length(q);
    float I = 0.0;
    for (int l = 0; l < 3; l++) {
        float n = (70.0 + 55.0 * float(l)) * dens;
        float k = a / TAU * n;
        float id = floor(k) + float(l) * 91.0;
        float f = fract(k) - 0.5;
        float h1 = hash11(id * 1.37 + seed);
        float h2 = hash11(id * 3.11 + seed + 5.0);
        float ph = fract(h1 + t / 20.0 * (0.5 + h2) * spd * 0.8);
        float head = ph * 1.7 * sc * grow;
        float len = (0.10 + 0.55 * h2) * sc;
        float along = (head - r) / len;
        float rad = step(0.0, along) * step(along, 1.0) * pow(1.0 - along, 1.3);
        float w = 0.12 + 0.35 * h1;
        float prof = exp(-f * f / (w * w * 0.06));
        I += rad * prof * (0.5 + h2) * step(0.25, hash11(id * 5.3 + seed)) * smoothstep(0.02, 0.2, r);
    }
    float S = 0.0;
    for (int i = 0; i < 22; i++) {
        float fi = float(i);
        vec2 pos = (vec2(hash11(fi * 3.7 + seed), hash11(fi * 5.9 + seed + 2.0)) - 0.5) * vec2(1.9, 1.7) * sc;
        float tw = pow(0.5 + 0.5 * sin(t * 0.45 * spd + fi * 2.3), 3.0);
        S += sparkle(q - pos, (0.02 + 0.03 * hash11(fi * 1.3 + seed)) * sc) * tw;
    }
    float glow = exp(-r * r / (0.03 * sc * sc)) * 0.35 * grow;
    return ColS1.rgb * (I + S) + ColS2.rgb * (glow + 0.3 * I);
}

// ---- lightning shape: the real "electric" arc model (Sketchfab, That one larry, CC-BY-4.0), reduced to 59 segments of its branch tree
// node coordinates: t along the axis (0 top .. 1 bottom), u / v sideways, in units of the axis length
const int BN = 59;
const float BT[60] = float[60](0.3091, 0.2646, 0.2550, 0.2464, 0.2317, 0.2275, 0.2463, 0.2443, 0.2615, 0.1134, 0.1979, 0.3236, 0.3649, 0.4150, 0.4700, 0.5181, 0.5391, 0.5605, 0.5769, 0.6144, 0.6535, 0.7070, 0.7419, 0.7648, 0.7593, 0.8922, 0.9360, 0.0002, 0.6081, 0.5689, 0.5701, 0.5713, 0.6058, 0.6302, 0.6694, 0.5795, 0.6337, 0.6067, 0.6118, 0.5882, 0.4502, 0.6470, 0.6639, 0.6518, 0.6325, 0.6274, 0.6540, 0.4649, 0.4689, 0.3819, 0.4020, 0.4353, 0.4251, 0.3803, 0.9634, 0.7444, 0.7503, 0.6905, 0.7135, 0.7086);
const float BU[60] = float[60](-0.0870, -0.0574, -0.0534, -0.0438, -0.0185, -0.0425, -0.0345, -0.0483, -0.0616, -0.0016, -0.0154, -0.0294, 0.0122, 0.0332, 0.0292, 0.0016, 0.0023, 0.0395, 0.0520, 0.0740, 0.0682, 0.0460, 0.0405, 0.0328, 0.0280, 0.0142, -0.0023, 0.0008, -0.0383, -0.0362, 0.0138, 0.0176, 0.0018, 0.0262, 0.0386, -0.0079, 0.0472, 0.0456, 0.0423, 0.0505, 0.0215, 0.1043, 0.1062, 0.0995, 0.0776, 0.1012, 0.1107, 0.1324, 0.0593, 0.0268, 0.0585, 0.0889, 0.0158, 0.0207, -0.0027, 0.0452, 0.0369, 0.0526, 0.0572, 0.1234);
const float BV[60] = float[60](-0.0270, -0.0345, -0.0383, -0.0492, 0.0068, -0.0349, -0.0690, -0.0852, -0.1355, -0.0229, 0.0218, -0.0235, -0.0584, -0.0485, -0.0446, -0.0251, -0.0466, -0.0725, -0.0763, -0.0696, -0.0647, -0.0416, -0.0467, -0.0609, -0.0506, -0.0088, -0.0285, -0.0025, -0.1517, -0.1348, -0.1109, -0.1001, -0.0904, -0.0966, -0.1084, -0.1141, -0.0966, -0.0813, -0.0791, -0.0797, -0.1735, -0.0567, -0.0608, -0.0668, -0.0841, -0.0601, -0.0489, -0.1011, -0.0742, -0.0903, -0.1152, -0.1297, -0.1480, -0.0804, -0.0049, -0.0056, -0.0428, -0.0464, -0.0083, -0.0365);
const int BA[59] = int[59](0, 1, 2, 3, 3, 4, 4, 4, 6, 7, 9, 9, 11, 12, 12, 13, 14, 14, 15, 16, 17, 17, 18, 18, 19, 20, 20, 21, 21, 21, 22, 23, 23, 24, 25, 26, 28, 29, 30, 30, 30, 32, 34, 36, 37, 37, 38, 40, 41, 41, 41, 42, 46, 47, 49, 49, 49, 50, 55);
const int BB[59] = int[59](1, 2, 3, 5, 6, 5, 10, 11, 7, 8, 10, 27, 12, 13, 53, 14, 15, 48, 16, 17, 18, 31, 19, 39, 45, 44, 57, 22, 57, 58, 56, 24, 25, 56, 26, 54, 29, 35, 31, 32, 35, 33, 36, 38, 38, 39, 44, 52, 43, 45, 46, 43, 59, 48, 50, 52, 53, 51, 58);
float bsg(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a, ba = b - a;
    return length(pa - ba * clamp(dot(pa, ba) / max(dot(ba, ba), 1e-9), 0.0, 1.0));
}
vec2 bPt(int i, vec2 o, vec2 d, vec2 n, float len, float cr, float sr, float mir) {
    return o + d * (len * BT[i]) + n * (len * mir * (BU[i] * cr + BV[i] * sr));
}
// distance of p to the whole bolt that starts at o, runs along d for len; the 3D shape is rolled by roll around its axis
float boltD(vec2 p, vec2 o, vec2 d, float len, float roll, float mir) {
    vec2 n = vec2(-d.y, d.x);
    // quick reject: the bolt lies inside a circle around its middle
    if (length(p - (o + d * (len * 0.5))) > len * 0.56 + 0.05) return 1e9;
    float cr = cos(roll), sr = sin(roll);
    float dm = 1e9;
    for (int i = 0; i < BN; i++) {
        dm = min(dm, bsg(p, bPt(BA[i], o, d, n, len, cr, sr, mir), bPt(BB[i], o, d, n, len, cr, sr, mir)));
    }
    return dm;
}

// 2: manga lightning explosion - bolts of the electric-arc model's shape leaving the centre, re-rolled over time
vec3 shLightning(vec2 q, float t, float grow, float sc, float spd, float dens, float seed) {
    float a = atan(q.y, q.x), r = length(q);
    float tf = floor(t * 0.6 * spd);
    float core = exp(-r * r / (0.012 * sc * sc)) * 1.6 + exp(-r * r / (0.09 * sc * sc)) * 0.6;
    float bolt = 0.0, glow = 0.0;
    for (int i = 0; i < 9; i++) {
        float fi = float(i);
        float a0 = hash11(fi * 7.13 + seed) * TAU + (hash11(fi * 2.9 + tf + seed) - 0.5) * 0.35;
        float reach = (0.55 + 0.85 * hash11(fi * 3.3 + seed)) * sc * grow;
        float w = (0.010 + 0.012 * hash11(fi * 1.9 + seed)) * sc;
        float dm = boltD(q, vec2(0.0), vec2(cos(a0), sin(a0)), reach, hash11(fi * 5.7 + tf * 1.3 + seed) * TAU, hash11(fi * 8.1 + seed) > 0.5 ? 1.0 : -1.0);
        bolt += smoothstep(w, w * 0.25, dm);
        glow += exp(-dm / (w * 6.0)) * 0.3 * step(0.01, reach);
    }
    float lines = step(0.78, hash11(floor(a * 130.0 * dens) + seed)) * smoothstep(0.12, 0.9, r / sc) * 0.3 * grow;
    float dust = step(0.985, hash21(floor(q * 180.0) + tf)) * exp(-r / (0.6 * sc)) * 0.8;
    return ColS1.rgb * (clamp(core, 0.0, 1.8) + clamp(bolt, 0.0, 1.0) + lines + dust) + ColS2.rgb * (glow * 0.9 + core * 0.15);
}

// 3: falling light streaks (q already rotated, streaks run along y)
vec3 shRain(vec2 q, float t, float sc, float spd, float dens, float seed) {
    float cols = 34.0 * dens;
    float x = q.x * cols;
    float id = floor(x);
    float f = fract(x) - 0.5;
    float h1 = hash11(id * 1.7 + seed);
    float h2 = hash11(id * 4.3 + seed + 9.0);
    float flow = q.y * 3.0 / sc + t / 20.0 * spd * (1.5 + 3.0 * h2) + h1 * 40.0;
    float n = vnoise(vec2(flow, id * 3.1)) * 0.7 + vnoise(vec2(flow * 2.3 + 7.0, id * 5.7)) * 0.5;
    float band = smoothstep(0.5, 0.85, n);
    float wcol = 5.0 + 60.0 * h1 * h1;
    float core = exp(-f * f * wcol * 4.0) * band;
    float soft = exp(-f * f * wcol * 0.4) * band * 0.35;
    return ColS1.rgb * core * 1.4 + ColS2.rgb * soft * 1.2;
}

// 4: cartoon speed lines + crescent splats
vec3 shSplat(vec2 q, float t, float grow, float sc, float spd, float dens, float seed) {
    float a = atan(q.y, q.x), r = length(q);
    float tf = floor(t * 0.5 * spd);
    float n = 64.0 * dens;
    float k = a / TAU * n;
    float id = floor(k);
    float f = fract(k) - 0.5;
    float h1 = hash11(id * 1.3 + seed + tf * 7.0);
    float h2 = hash11(id * 2.9 + seed + tf * 3.0 + 4.0);
    float r0 = (0.12 + 0.5 * h1) * sc * grow;
    float r1 = r0 + (0.25 + 0.8 * h2) * sc * grow;
    float w = (0.025 + 0.12 * smoothstep(0.0, 1.2, r / sc)) * (0.4 + h2);
    float seg = step(r0, r) * step(r, r1) * step(0.35, hash11(id * 6.1 + seed + tf));
    float lineM = seg * smoothstep(w, w * 0.2, abs(f));
    float lineG = seg * exp(-abs(f) / (w * 3.0)) * 0.25;
    float sM = 0.0, sG = 0.0;
    for (int i = 0; i < 16; i++) {
        float fi = float(i);
        float hs = hash11(fi * 5.3 + seed);
        float tt = hs + t / 20.0 * spd * 0.9;
        float cyc = floor(tt);
        float ph = fract(tt);
        float ang = hash11(fi * 2.1 + seed + cyc * 13.7) * TAU;
        float rad = (0.05 + ph * 0.55) * sc * grow;
        float size = (0.03 + 0.05 * hash11(fi * 7.7 + seed + cyc)) * sc * (1.0 - ph * 0.6);
        vec2 dir = vec2(cos(ang), sin(ang));
        vec2 c = dir * rad;
        float d1 = length(q - c) - size;
        float d2 = length(q - (c - dir * size * 0.55)) - size * 0.85;
        float fade = 1.0 - smoothstep(0.8, 1.0, ph);
        sM += smoothstep(0.006, -0.006, max(d1, -d2)) * fade;
        sG += exp(-max(d1, 0.0) / (0.012 * sc)) * 0.35 * fade;
    }
    return ColS1.rgb * clamp(lineM + sM, 0.0, 1.0) + ColS2.rgb * (lineG + sG);
}

// radial ink wedges (returns ink coverage)
float inkRadial(float a, float r, float n, float seed, float tf, float sc) {
    float rn = r / sc;
    float k = a / TAU * n + (vnoise(vec2(a * 40.0, rn * 18.0)) - 0.5) * 0.9;
    float id = floor(k);
    float f = fract(k);
    float h = hash11(id * 1.7 + seed + tf * 3.0);
    float h2 = hash11(id * 4.1 + seed + tf);
    float w = clamp((0.12 + 0.7 * h) * (0.3 + 1.4 * rn), 0.0, 0.97);
    float ink = smoothstep(w + 0.03, w - 0.03, abs(f - 0.5) * 2.0);
    ink *= step(0.06 + 0.4 * h2, rn) * smoothstep(0.04, 0.3, rn);
    return ink;
}

// 5: manga radial ink lines
float shRadialInk(vec2 q, float t, float sc, float spd, float dens, float seed) {
    float a = atan(q.y, q.x), r = length(q);
    float tf = floor(t * 0.5 * spd);
    float ink = inkRadial(a, r, 70.0 * dens, seed, tf, sc);
    float speck = step(0.96, hash21(floor(q * 160.0) + tf)) * smoothstep(0.1, 0.6, r / sc);
    return max(ink, speck * 0.85);
}

// 6: diagonal ink streaks with splatter (q rotated; stripes run along x)
float shDiagInk(vec2 q, float t, float grow, float sc, float spd, float dens, float seed) {
    float N = 46.0 * dens;
    float u = q.y * N;
    float id = floor(u);
    float f = fract(u);
    float tf = floor(t * 0.2 * spd);
    float h1 = hash11(id * 1.7 + seed + tf);
    float h2 = hash11(id * 3.9 + seed + tf + 7.0);
    float front = (grow * 2.6 - 1.3) * sc;
    float head = front - h1 * 0.7 * sc;
    float len = (0.5 + 1.4 * h2) * sc;
    float tail = head - len;
    float x = q.x;
    float vis = step(tail, x) * step(x, head);
    float tp = clamp((x - tail) / len, 0.0, 1.0);
    float w = (0.15 + 0.75 * h1) * (1.0 - tp * 0.95) * (0.8 + 0.4 * vnoise(vec2(x * 40.0, id)));
    float ink = vis * smoothstep(w + 0.04, w - 0.04, abs(f - 0.5) * 2.0);
    vec2 g = q * 38.0;
    vec2 cell = floor(g);
    float hh = hash21(cell + seed);
    vec2 off = (vec2(hash21(cell + 3.1), hash21(cell + 8.7)) - 0.5) * 0.5;
    float d = length(fract(g) - 0.5 - off);
    float rad = 0.08 + 0.25 * hash21(cell + 5.5);
    float splat = step(0.9, hh) * smoothstep(rad + 0.05, rad - 0.05, d) * step(x, front) * step(front - 1.4 * sc, x);
    return max(ink, splat);
}

// 7: ink eye burst (returns ink coverage; paper is everywhere)
float shEye(vec2 q, float t, float grow, float sc, float spd, float dens, float seed) {
    float a = atan(q.y, q.x), r = length(q);
    float tf = floor(t * 0.5 * spd);
    float R0 = 0.25 * sc * (0.35 + 0.65 * grow);
    float spike = (vnoise(vec2(a * 5.0, tf * 0.3)) - 0.5) * 0.3 + (hash11(floor(a * 70.0) + tf) - 0.5) * 0.12;
    float R = R0 * (1.0 + spike);
    float inside = smoothstep(R + 0.006, R - 0.006, r);
    float outer = inkRadial(a, r, 52.0 * dens, seed, tf, sc) * smoothstep(R * 1.25, R * 1.55, r);
    float rays = inkRadial(a, r, 90.0, seed + 3.0, tf, sc);
    return max(outer, inside * (1.0 - 0.75 * rays));
}

// ---- real character mask: pixels whose depth got nearer while BBS drew the film actors ----
float linDepth(float d) {
    vec4 v = InvProj * vec4(0.0, 0.0, d * 2.0 - 1.0, 1.0);
    return abs(v.z / v.w);
}
float maskRaw(vec2 u) {
    float a = texture(Sampler2, u).r;
    float b = texture(Sampler3, u).r;
    if (b >= 0.99999) return 0.0;
    float la = linDepth(a), lb = linDepth(b);
    return (la - lb > 0.02 + 0.004 * lb) ? 1.0 : 0.0;
}
float maskSmooth(vec2 u, vec2 px) {
    float m = 0.0;
    for (int i = -1; i <= 1; i++)
        for (int j = -1; j <= 1; j++)
            m += maskRaw(u + vec2(float(i), float(j)) * px);
    return smoothstep(0.32, 0.68, m / 9.0);
}
// distance (screen-height units) to the nearest character pixel, 100 when none is close
float maskEdge(vec2 u, vec2 k) {
    for (int i = 1; i <= 6; i++) {
        float r = float(i) * 0.012;
        float m = 0.0;
        for (int j = 0; j < 8; j++) {
            float a = float(j) * 0.785398;
            m = max(m, maskRaw(u + vec2(cos(a), sin(a)) * r * k));
        }
        if (m > 0.5) return r;
    }
    return 100.0;
}

const uint CRK[160] = uint[160](0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00004000u,0x00018000u,0x00020000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00001000u,0x00001000u,0x00046000u,0x00098000u,0x00010000u,0x00020000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00001000u,0x00001000u,0x00501000u,0x00A46000u,0x00098000u,0x00010000u,0x00010000u,0x00024000u,0x00008000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00004000u,0x00009000u,0x01041000u,0x02581400u,0x00A46800u,0x00098000u,0x00010000u,0x00010000u,0x00025000u,0x0000A000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00010000u,0x00024000u,0x04049000u,0x09041000u,0x02581500u,0x00A46A40u,0x00098080u,0x00010000u,0x00010000u,0x00025400u,0x0001A800u,0x00020000u,0x00000000u,0x00000000u,0x00000000u,0x00000000u,0x00051000u,0x000A6000u,0x14049000u,0x29041100u,0x02581500u,0x00A46A40u,0x00098090u,0x00010020u,0x00010400u,0x00025400u,0x0001A900u,0x00060200u,0x00080000u,0x00000000u,0x00000000u,0x00000400u,0x00051800u,0x000A6000u,0x14049100u,0x29041100u,0x02581500u,0x00646A40u,0x00898090u,0x00010110u,0x00050620u,0x000A5400u,0x0001A900u,0x00560240u,0x00A80080u,0x00000000u,0x00000000u,0x00000500u,0x00051A00u,0x040A6050u,0x141491A0u,0x69241100u,0x82581500u,0x00646A40u,0x00498490u,0x01810910u,0x02050620u,0x005A5400u,0x00A1A904u,0x00560258u,0x01A901A0u,0x02020200u,0x20021000u,0x01102540u,0x06251A84u,0x040A6058u,0x141491A4u,0x69241108u,0x82581500u,0x00646A40u,0x00498490u,0x11810910u,0x26050621u,0x045A5406u,0x08A1A904u,0x00560258u,0x05A90590u,0x1A010A20u,0x21121010u,0x01102560u,0x06251A84u,0x040A6058u,0x141491A5u,0x6924110Au,0x82581500u,0x00646A45u,0x4049849Au,0x91810910u,0x26050621u,0x045A5406u,0x58A1A904u,0xA0560258u,0x05A90590u,0x1A010A10u);
int crackPx(int stage, ivec2 q) {
    uint row = CRK[stage * 16 + q.y];
    return int((row >> uint(q.x * 2)) & 3u);
}
// Minecraft block-break cracks on the (black) screen; the light-grey texels catch a moving light reflection
vec3 shCrack(vec2 q, float t, float prog, float sc, float spd, float dens, float seed, vec3 c1, vec3 c2, float asp) {
    float n = max(1.0, floor(dens / sc + 0.5));
    float cols = n < 1.5 ? 1.0 : floor(n * asp + 0.5);
    vec2 g = vec2((q.x / asp + 0.5) * cols, (q.y + 0.5) * n);
    vec2 cell = floor(g);
    vec2 f = fract(g);
    float h = hash21(cell + seed);
    if (h > 0.5) f.x = 1.0 - f.x;
    if (fract(h * 7.0) > 0.5) f.y = 1.0 - f.y;
    if (fract(h * 13.0) > 0.5) f = f.yx;
    float delay = (cols * n) > 1.5 ? fract(h * 3.7) * 1.8 : 0.0;
    float sg = clamp(prog / 0.7 * 10.0 - delay, 0.0, 9.99);
    int st = int(sg);
    ivec2 px = ivec2(min(f * 16.0, vec2(15.0)));
    int s = crackPx(st, px);
    if (s == 0) return vec3(0.0);
    float lvl = s == 2 ? 1.0 : 0.38;
    float a = 0.75;
    float v = dot(q, vec2(cos(a), sin(a)));
    float pos = fract(t * 0.012 * max(spd, 0.02) + 0.2);
    float c = mix(-1.1, 1.1, pos);
    float band = exp(-pow((v - c) / 0.2, 2.0));
    float pos2 = fract(t * 0.007 * max(spd, 0.02) + 0.65);
    float band2 = 0.5 * exp(-pow((v - mix(1.1, -1.1, pos2)) / 0.3, 2.0));
    float sp = hash21(floor(f * 16.0) + cell * 17.0 + floor(t * 0.4));
    float glint = 0.3 + 0.95 * max(band, band2) + 0.35 * step(0.94, sp);
    return mix(c1, c2, clamp(band, 0.0, 1.0)) * lvl * glint;
}

void main() {
    float t = P0.x, prog = P0.y, amt = P0.z, asp = P0.w;
    int mode0 = int(P1.x + 0.5);
    bool hideScene = mode0 >= 10;                       // "hide backdrop detail": flat, clean backdrop
    int mode = hideScene ? mode0 - 10 : mode0;
    float th = P1.y, worldMix = hideScene ? 0.0 : P1.z, distort = P1.w;
    float R = P2.x, H = P2.y, aura = P2.z, auraW = P2.w * 0.01;
    float nStars = P3.x, starSize = P3.y, seed = P3.z, rate = P3.w;
    float lines = P4.x, shock = P4.y, burst = P4.z, flash = P4.w;
    vec2 ctr = P5.xy;
    float grain = P5.z, post = P5.w;

    vec2 p = (uv - ctr) * vec2(asp, 1.0);
    float rr = length(p);
    float tq = floor(t / 2.0);

    // shockwave refraction
    float sr = prog * 1.6;
    float ring = exp(-pow((rr - sr) / 0.06, 2.0)) * shock;
    vec2 uv2 = uv + normalize(p + vec2(1e-5)) * ring * 0.03 * vec2(1.0 / asp, 1.0);

    vec3 scene = texture(Sampler0, uv2).rgb;
    float depth = texture(Sampler1, uv2).r;
    float luma = dot(scene, vec3(0.299, 0.587, 0.114));

    // world position relative to camera
    vec4 ndc = vec4(uv2 * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 vp = InvProj * ndc;
    vp /= vp.w;
    vec3 wp = (CamRot * vec4(vp.xyz, 1.0)).xyz;

    float edge = 100.0;
    int cm = int(floor(P7.w + 0.0001));
    bool useCyl = cm == 3 && P8.x < 0.5;   // shader packs: no usable depth, characters come from the analytic bodies
    float shade = clamp(fract(P7.w + 0.0001) / 0.99, 0.0, 1.0);
    float Re = cm == 3 ? R * 1.5 : R;
    float band = cm == 3 ? R * 1.4 : 0.0;
    float sceneDist = depth < 0.99999 ? length(wp) : 1e9;
    vec4 vf = InvProj * vec4(uv2 * 2.0 - 1.0, 0.5, 1.0);
    vec3 rd = normalize((CamRot * vec4(vf.xyz / vf.w, 1.0)).xyz);
    vec2 r0 = rayBody(rd, Actor0, Re, H, sceneDist, band), r1 = rayBody(rd, Actor1, Re, H, sceneDist, band);
    vec2 r2 = rayBody(rd, Actor2, Re, H, sceneDist, band), r3 = rayBody(rd, Actor3, Re, H, sceneDist, band);
    vec2 r4 = rayBody(rd, Actor4, Re, H, sceneDist, band), r5 = rayBody(rd, Actor5, Re, H, sceneDist, band);
    vec2 rb = r0;
    if (r1.x < rb.x) rb = r1;
    if (r2.x < rb.x) rb = r2;
    if (r3.x < rb.x) rb = r3;
    if (r4.x < rb.x) rb = r4;
    if (r5.x < rb.x) rb = r5;
    edge = rb.x;
    float pw = rb.y * 0.0012;
    if (useCyl) {
        edge = 100.0;
        pw = 0.0;
        if (depth < 0.99999) {
            float Rc = R * 1.6 + sceneDist * 0.004;
            edge = min(min(cylDist(wp, Actor0, Rc, H), cylDist(wp, Actor1, Rc, H)),
                       min(min(cylDist(wp, Actor2, Rc, H), cylDist(wp, Actor3, Rc, H)),
                           min(cylDist(wp, Actor4, Rc, H), cylDist(wp, Actor5, Rc, H))));
            pw = sceneDist * 0.0006;
        }
    }
    if (rb.x < 50.0 && !useCyl) {
        vec3 np = rd * rb.y;
        float n1 = vnoise3(np * 4.0 + vec3(0.0, 0.0, tq * 1.7));
        float n2 = vnoise3(np * 16.0 + vec3(tq * 3.1, 0.0, 0.0));
        edge += ((n1 - 0.5) * distort * 0.35 + (n2 - 0.5) * distort * 0.10) * min(1.0, 8.0 / max(rb.y, 1.0) + 0.2);
    }
    float mask = 1.0 - smoothstep(-0.015 - pw, 0.015 + pw, edge);

    if (P8.y > 0.5) {
        // real silhouette of the characters (wobbles a little like a hand drawn edge)
        vec2 nq = uv * vec2(asp, 1.0) * 9.0;
        vec2 wob = (vec2(vnoise(nq + tq * 1.7), vnoise(nq + 17.0 - tq * 1.3)) - 0.5) * distort * 0.006;
        mask = maskSmooth(uv2 + wob, P8.zw);
        edge = 100.0;
        if (mask > 0.5) edge = -0.01;
        else if (aura > 0.001) edge = maskEdge(uv2, vec2(1.0 / asp, 1.0)) * 1.6;
    }

    float gate = 1.0;
    if (P8.x > 0.5) {
        // shader pack: depth based silhouettes may be missing, so add a colour based one inside the character capsule:
        // a pixel belongs to the character when it differs from the backdrop seen just left / right of the body
        float Rf = R * 1.4;
        float bt = cm == 3 ? max(0.03, 2.0 - H) : 0.0;               // height is trimmed from below
        float Ht = cm == 3 ? max(H, 2.0) + 0.1 - bt : H;
        vec4 T0 = vec4(Actor0.x, Actor0.y + bt, Actor0.z, Actor0.w), T1 = vec4(Actor1.x, Actor1.y + bt, Actor1.z, Actor1.w);
        vec4 T2 = vec4(Actor2.x, Actor2.y + bt, Actor2.z, Actor2.w), T3 = vec4(Actor3.x, Actor3.y + bt, Actor3.z, Actor3.w);
        vec4 T4 = vec4(Actor4.x, Actor4.y + bt, Actor4.z, Actor4.w), T5 = vec4(Actor5.x, Actor5.y + bt, Actor5.z, Actor5.w);
        vec2 c0 = rayBody(rd, T0, Rf, Ht, 1e9, 0.0), c1 = rayBody(rd, T1, Rf, Ht, 1e9, 0.0);
        vec2 c2 = rayBody(rd, T2, Rf, Ht, 1e9, 0.0), c3 = rayBody(rd, T3, Rf, Ht, 1e9, 0.0);
        vec2 c4 = rayBody(rd, T4, Rf, Ht, 1e9, 0.0), c5 = rayBody(rd, T5, Rf, Ht, 1e9, 0.0);
        vec2 cb = c0;
        if (c1.x < cb.x) cb = c1;
        if (c2.x < cb.x) cb = c2;
        if (c3.x < cb.x) cb = c3;
        if (c4.x < cb.x) cb = c4;
        if (c5.x < cb.x) cb = c5;
        if (cb.x < 0.03 && cb.y > 0.1) {
            vec4 vt = InvProj * vec4(0.0, 1.0, 0.5, 1.0);
            float tanH = abs(vt.y / vt.z);
            float ru = Rf / (cb.y * tanH) * 0.5;          // body radius in screen-height units
            vec2 o1 = vec2(2.3 * ru / asp, 0.0), o2 = vec2(3.4 * ru / asp, 0.0);
            vec3 b1 = texture(Sampler0, uv2 - o1).rgb, b2 = texture(Sampler0, uv2 + o1).rgb;
            vec3 b3 = texture(Sampler0, uv2 - o2).rgb, b4 = texture(Sampler0, uv2 + o2).rgb;
            float dd = min(min(length(scene - b1), length(scene - b2)), min(length(scene - b3), length(scene - b4)));
            float fm = smoothstep(0.10, 0.22, dd) * smoothstep(0.03, -0.03, cb.x);
            float core = smoothstep(-0.95 * R + 0.04, -0.95 * R - 0.04, cb.x);   // solid core: head, torso, legs never get holes

            if (P8.y > 0.5) {
                // depth silhouette available: union with the colour silhouette + core, so an empty depth mask never loses the character
                mask = max(mask, fm);
                if (fm > 0.5) edge = -0.01;
            } else {
                mask = fm;
                if (fm > 0.5) edge = -0.01;
                else edge = max(cb.x, 0.0);
            }
        } else if (P8.y < 0.5) {
            mask = 0.0;
            edge = max(cb.x, 0.0);
        }
        if (P8.y > 0.5 && !(cb.x < R * 0.6 && cb.y > 0.1)) {
            // shader packs: the depth difference can leak onto the floor and walls, so only trust it close to a character
            gate = 0.0;
            mask = 0.0;
            edge = max(cb.x, 0.0);
        }
    }

    vec3 bg = ColBg.rgb, ink = ColInk.rgb, acc = ColAccent.rgb;
    vec3 sceneP = post > 0.5 ? floor(scene * post + 0.5) / post : scene;

    vec3 world;
    if (mode == 1) {
        world = luma > th ? bg : ink;
    } else if (mode == 2) {
        world = mix(bg, vec3(1.0) - sceneP, 0.85);
    } else if (mode == 4) {
        vec2 cell = fract(uv * vec2(asp, 1.0) * 70.0) - 0.5;
        float dotR = (1.0 - luma) * 0.75;
        float dots = smoothstep(dotR + 0.06, dotR - 0.06, length(cell));
        world = mix(bg, acc, dots);
    } else {
        world = bg;
    }
    world = mix(world, sceneP, worldMix);
    if (hideScene) world = bg;

    // overlay shapes (behind the characters)
    int shape = int(P6.x + 0.5);

    if (shape > 0) {
        float sc = max(P6.y, 0.05), spd = P6.z, dens = max(P6.w, 0.05);
        float glowK = P7.x, rotA = P7.y, fillA = P7.z;
        vec2 qs = rot2(p, rotA);
        float grow = 1.0 - pow(1.0 - clamp(prog / 0.2, 0.0, 1.0), 3.0);

        if (shape <= 4 || shape == 8) {
            vec3 add = vec3(0.0);
            world = mix(world, ColBg.rgb, fillA);

            if (shape == 1) add = shStarburst(qs, t, grow, sc, spd, dens, seed);
            else if (shape == 2) add = shLightning(qs, t, grow, sc, spd, dens, seed);
            else if (shape == 3) add = shRain(qs, t, sc, spd, dens, seed);
            else if (shape == 8) add = shCrack(qs, t, prog, sc, spd, dens, seed, ColS1.rgb, ColS2.rgb, asp);
            else add = shSplat(qs, t, grow, sc, spd, dens, seed);

            world = clamp(world + add * glowK, 0.0, 1.0);
        } else {
            float inkA = 0.0;

            if (shape == 5) inkA = shRadialInk(qs, t, sc, spd, dens, seed);
            else if (shape == 6) inkA = shDiagInk(qs, t, grow, sc, spd, dens, seed);
            else inkA = shEye(qs, t, grow, sc, spd, dens, seed);

            world = mix(world, ColS2.rgb, fillA);
            world = mix(world, ColS1.rgb, clamp(inkA, 0.0, 1.0));

            if (shape == 7) {
                world += ColAccent.rgb * exp(-dot(qs, qs) / (0.002 * sc * sc)) * 1.2 * glowK;
            }
        }
    }

    vec3 paper3 = bg;
    if (shape >= 5 && shape != 8) paper3 = mix(bg, ColS2.rgb, P7.z);
    else if (shape > 0) paper3 = mix(bg, ColBg.rgb, P7.z);
    float pl3 = dot(paper3, vec3(0.299, 0.587, 0.114));
    float gr = (vnoise(uv * vec2(asp, 1.0) * 420.0 + floor(t) * 7.3) - 0.5) * grain;
    vec3 charCol = ink;
    float wl = dot(world, vec3(0.299, 0.587, 0.114));

    // stable backdrop colour of this impact (not the per-pixel lines), so the character flips once per impact
    vec3 paper = bg;
    if (shape >= 5 && shape != 8) paper = mix(bg, ColS2.rgb, P7.z);
    else if (shape > 0) paper = mix(bg, ColBg.rgb, P7.z);
    float pl = dot(paper, vec3(0.299, 0.587, 0.114));

    if (cm == 1) charCol = pl > 0.5 ? ink : ColInk2.rgb;
    else if (cm == 2) charCol = vec3(1.0) - paper;
    else if (cm == 5) charCol = scene;   // natural: the character keeps its own colours
    else if (cm == 4) {
        // detailed grey: the real character (eyes, body, hands) as grey tones, dark on a bright backdrop, light on a dark one
        float g = clamp((dot(scene, vec3(0.299, 0.587, 0.114)) - 0.5) * 1.7 + 0.5, 0.0, 1.0);
        vec3 hi = mix(ink, ColInk2.rgb, 0.55);
        vec3 lo = mix(ColInk2.rgb, ink, 0.55);
        charCol = pl > 0.5 ? mix(ink, hi, g) : mix(lo, ColInk2.rgb, g);
    }
    else if (cm == 3) {
        float Ln = clamp((dot(scene, vec3(0.299, 0.587, 0.114)) - 0.05) / 0.85, 0.0, 1.0);
        vec3 onDark = ColInk2.rgb * mix(mix(0.5, 1.0, Ln), 1.0, 1.0 - (1.0 - shade) * (1.0 - shade)) * (1.0 + 0.2 * shade);
        vec3 onBright = mix(ColInk.rgb, vec3(0.3), pow(1.0 - Ln, 1.6) * (1.0 - shade) * (1.0 - shade));
        charCol = mix(onDark, onBright, smoothstep(0.45, 0.55, pl3));
    }
    if (cm == 3 || cm == 5) gr = 0.0;
    vec3 actor = clamp(charCol + gr, 0.0, 1.0);
    vec3 col = mix(world, actor, mask);

    if (P8.y > 0.5) {
        // thin outline around the real silhouette, opposite in brightness to the character, so it never melts into the lines
        vec2 kk = vec2(1.0 / asp, 1.0);
        float cov = 0.0;
        for (int j = 0; j < 8; j++) {
            if (gate < 0.5) break;
            float an = float(j) * 0.785398;
            vec2 dv = vec2(cos(an), sin(an)) * kk;
            cov = max(cov, maskRaw(uv2 + dv * 0.004));
            cov = max(cov, maskRaw(uv2 + dv * 0.008));
        }
        vec3 rc = dot(actor, vec3(0.299, 0.587, 0.114)) > 0.5 ? vec3(0.0) : vec3(1.0);
        if (cm != 5) col = mix(col, rc, cov * (1.0 - mask));
    }

    // aura glow around the actor
    float halo = aura * exp(-max(edge, 0.0) / max(auraW, 0.001)) * (1.0 - mask);
    if (cm == 3) {
        // waves travelling outward over the floor glow
        float ph = max(edge, 0.0) / max(auraW, 0.001);
        halo *= 0.55 + 0.45 * sin(ph * 9.0 - P0.x * 0.45);
    }
    col = mix(col, acc, clamp(halo, 0.0, 1.0));

    // speed lines
    if (lines > 0.001) {
        float a = atan(p.y, p.x);
        float k = a * 40.0;
        float cell = floor(k);
        float hh = hash11(cell + tq * 13.1 + seed);
        float w = fract(k);
        float line = step(1.0 - lines * 0.55, hh) * smoothstep(0.0, 0.25, w) * smoothstep(1.0, 0.75, w);
        float inner = smoothstep(0.22, 0.65, rr);
        col = mix(col, acc, line * inner);
    }

    // ink burst
    if (burst > 0.001) {
        float a = atan(p.y, p.x);
        float spike = vnoise(vec2(a * 6.0, 3.0 + tq));
        float br = burst * 0.35 * (0.45 + spike);
        col = mix(col, ink, step(rr, br));
    }

    // shock ring
    col = mix(col, acc, clamp(ring * 0.9, 0.0, 1.0));

    // stars / sparkles
    float sd = seed + floor(t * rate / 20.0) * 17.0;
    for (int i = 0; i < 40; i++) {
        if (float(i) >= nStars) break;
        float fi = float(i);
        vec2 sp = vec2(hash11(fi * 3.17 + sd), hash11(fi * 7.31 + sd + 5.0));
        vec2 q = (uv - sp) * vec2(asp, 1.0);
        float sz = starSize * (0.4 + hash11(fi * 1.7 + sd) * 1.2) * (0.65 + 0.35 * sin(t * 0.8 + fi));
        float st = sqrt(abs(q.x)) + sqrt(abs(q.y));
        float s = sqrt(max(sz, 1e-4));
        float m = 1.0 - smoothstep(s * 0.85, s, st);
        col = mix(col, ColStar.rgb, m);
    }

    // flash
    col = mix(col, bg, clamp(flash * pow(max(1.0 - prog, 0.0), 3.0), 0.0, 1.0));

    fragColor = vec4(mix(scene, col, clamp(amt, 0.0, 1.0)), 1.0);
}
