#version 150
// Body aura: flame tongues, soft glow, crisp outline, branching lightning and embers that hug the REAL silhouette
// of ONE actor (mask = depth got nearer while BBS drew the film actors, clipped to that actor's body column).
uniform sampler2D Sampler0;   // depth before the actors were drawn
uniform sampler2D Sampler1;   // depth after
uniform mat4 InvProj;
uniform mat4 InvView;   // camera-relative world <- view
uniform vec4 AP0;   // foot.xy, head.xy (uv)
uniform vec4 AP1;   // brightness*envelope, speed, flame scale, lightning amount
uniform vec4 AP2;   // core rgb, time
uniform vec4 AP3;   // edge rgb, seed
uniform vec4 AP4;   // texel w, texel h, aspect, glow width
uniform vec4 AP5;   // body half width (m), actor height (m), fill mode (1 = solid coloured silhouette), -
uniform vec4 AP6;   // actor position (camera relative world), 1 = analytic body (no usable depth, e.g. shader packs)
in vec2 uv;
out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
vec2 hash2(vec2 p) { return vec2(hash(p), hash(p + 17.31)); }
float vn(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}
float fbm(vec2 p) {
    float a = 0.5, s = 0.0;
    for (int i = 0; i < 4; i++) { s += a * vn(p); p *= 2.03; a *= 0.5; }
    return s;
}
float linDepth(float d) {
    vec4 v = InvProj * vec4(0.0, 0.0, d * 2.0 - 1.0, 1.0);
    return abs(v.z / v.w);
}

vec2 ctr, footP, headP;
float ah, asp, hw;

// everything that is attached to this actor is measured in 3D, so the aura looks the same from every camera angle
vec2 an(vec2 u) { return (u - ctr) * vec2(asp, 1.0) / ah; }   // noise space glued to the actor (no swimming when the camera moves)

float regionAt(vec2 u) {
    // generous screen-space bound, only used to skip pixels far away from the actor
    vec2 d = vec2((u.x - ctr.x) * asp, u.y - ctr.y);
    vec2 rr = vec2(ah * (0.7 + 1.6 * AP5.x / max(AP5.y, 0.1)), ah * 1.45);
    return 1.0 - smoothstep(0.88, 1.0, length(d / rr));
}
vec3 worldAt(vec2 u, float d) {
    vec4 v = InvProj * vec4(u * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
    v /= v.w;
    return (InvView * vec4(v.xyz, 1.0)).xyz;
}
float useDepth = 0.0;

// real silhouette: depth got nearer while the film was drawn, and the surface lies in this actor's 3D cylinder
float maskDepth(vec2 u) {
    float b = texture(Sampler1, u).r;
    if (b >= 0.99999) return 0.0;
    vec3 d = worldAt(u, b) - AP6.xyz;
    if (length(d.xz) > hw) return 0.0;
    if (d.y < -0.35 || d.y > AP5.y * 1.5 + 0.35) return 0.0;
    float a = texture(Sampler0, u).r;
    float la = linDepth(a), lb = linDepth(b);
    return (la - lb > 0.02 + 0.004 * lb) ? 1.0 : 0.0;
}
// surface of the final scene depth that lies inside this actor's body cylinder (works when no before/after silhouette exists, e.g. shader packs)
float maskScene(vec2 u) {
    float b = texture(Sampler1, u).r;
    if (b >= 0.99999) return 0.0;
    vec3 d = worldAt(u, b) - AP6.xyz;
    if (length(d.xz) > 0.55) return 0.0;
    return (d.y > 0.1 && d.y < AP5.y * 1.1 + 0.1) ? 1.0 : 0.0;
}
// body shape (head, torso+arms, legs) drawn straight in screen space around the actor: needs no depth and no world
// reconstruction, so it still works when those are unusable (used only when no real silhouette was found)
float maskBody(vec2 u) {
    vec2 d = vec2((u.x - ctr.x) * asp, u.y - ctr.y);
    float torso = length((d - vec2(0.0, 0.07 * ah)) / vec2(0.21 * ah, 0.21 * ah));
    float head = length((d - vec2(0.0, 0.39 * ah)) / vec2(0.115 * ah, 0.115 * ah));
    float legs = length((d - vec2(0.0, -0.27 * ah)) / vec2(0.115 * ah, 0.235 * ah));
    return (torso < 1.0 || head < 1.0 || legs < 1.0) ? 1.0 : 0.0;
}
// silhouette of THIS actor only
float maskA(vec2 u) {
    if (useDepth > 1.5) return maskScene(u);
    // depth silhouette + the final-depth body column: body parts drawn outside the before/after window (layered models) still count
    return useDepth > 0.5 ? max(maskDepth(u), maskScene(u)) : maskBody(u);
}

// distance from p to segment a-b
float seg(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a, ba = b - a;
    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-9), 0.0, 1.0);
    return length(pa - ba * h);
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

void main() {
    // dark colours: additive light can't show black, so the darker the colour the more it covers the scene instead
    float darkK = 1.0 - clamp(max(max(AP2.r, max(AP2.g, AP2.b)), max(AP3.r, max(AP3.g, AP3.b))) * 1.6, 0.0, 1.0);

    asp = AP4.z;
    footP = AP0.xy; headP = AP0.zw;
    ctr = (footP + headP) * 0.5;
    ah = max(abs(headP.y - footP.y), 0.02);
    hw = max(AP5.x * 2.2, 0.9);   // generous: arms stretched out must stay inside

    float reg = regionAt(uv);
    if (reg <= 0.001) discard;

    // which silhouette is usable? 1 = depth got nearer around the actor, 2 = final scene depth inside the body cylinder, else body shape
    float hitsS = 0.0;
    for (int i = 0; i < 8; i++) {
        for (int j = 0; j < 8; j++) {
            vec2 pu = ctr + vec2((float(i) / 7.0 - 0.5) * 0.9 * ah / asp, (float(j) / 7.0 - 0.5) * 0.95 * ah);
            if (AP6.w < 0.5 && maskDepth(pu) > 0.5) useDepth = 1.0;
            hitsS += maskScene(pu);
        }
    }
    if (useDepth < 0.5 && hitsS >= 3.0) useDepth = 2.0;

    float time = AP2.w;
    float seed = AP3.w;
    vec2 k = vec2(1.0 / asp, 1.0);
    float m0 = maskA(uv);
    float outside = 1.0 - m0;

    // ---- crisp outline just outside the silhouette
    float rimW = 0.0075 * ah;
    float rim = 0.0;
    for (int j = 0; j < 12; j++) {
        float an = float(j) * 0.5235988;
        vec2 dv = vec2(cos(an), sin(an)) * k;
        rim = max(rim, maskA(uv + dv * rimW));
        rim = max(rim, maskA(uv + dv * rimW * 0.5));
    }
    rim *= outside;

    // ---- soft glow: smooth spiral blur of the silhouette, a little stronger above the head
    float gw = AP4.w * 0.13 * ah;
    float g1 = 0.0, g2 = 0.0;
    for (int i = 0; i < 24; i++) {
        float fi = (float(i) + 0.5) / 24.0;
        float an = float(i) * 2.399963;
        vec2 dv = vec2(cos(an), sin(an)) * sqrt(fi) * k;
        g1 += maskA(uv + dv * gw * 0.45 + vec2(0.0, -gw * 0.10));
        g2 += maskA(uv + dv * gw * 1.4 + vec2(0.0, -gw * 0.45));
    }
    g1 /= 24.0; g2 /= 24.0;
    float glow = (g1 * 0.7 + g2 * 0.7) * outside;

    // ---- fill mode: the actor stays clearly visible as a solid, coloured silhouette (Matrix void)
    if (AP5.z > 0.5) {
        vec3 fc = AP3.rgb * m0 * 0.9 + AP2.rgb * rim * 1.3 + AP3.rgb * pow(glow, 1.3) * 0.9;
        float fcov = (m0 * 0.9 + rim * 1.3 + pow(glow, 1.3) * 0.9) * AP1.x * reg;
        fragColor = vec4(fc * AP1.x * reg, clamp(fcov, 0.0, 1.0) * darkK);
        return;
    }

    // ---- flames: silhouette smeared upwards, torn into tongues by rising noise
    float FH = AP1.z * 0.58 * ah;
    float fl = 0.0;
    for (int i = 0; i < 22; i++) {
        float t = (float(i) + 0.5 + (hash(uv * 311.0 + 0.37) - 0.5) * 0.8) / 22.0;
        float sw = (fbm(vec2(an(uv).x * 3.5 + seed, an(uv).y * 1.75 - time * 1.5)) - 0.5) * 0.55 * t * ah;
        float jx = (fract(float(i) * 0.7548776 + hash(uv * 97.0) * 0.12) - 0.5) * 2.0 * gw * 2.2 * (1.0 - 0.6 * t);   // wraps the flames round the body sides
        float m = maskA(uv - vec2((sw + jx) / asp, t * FH));
        fl += m * pow(1.0 - t, 1.3);
    }
    fl = clamp(fl / 22.0 / 0.43, 0.0, 1.0);
    float n2 = fbm(vec2(an(uv).x * 7.5 + seed * 1.7, an(uv).y * 4.0 - time * 2.7));
    float tongues = clamp((fl - 0.22 + (n2 - 0.5) * 0.75) * 2.6, 0.0, 1.0);
    tongues = tongues * tongues * (3.0 - 2.0 * tongues) * outside;
    float heat = clamp(fl * 1.2 + glow * 0.8, 0.0, 1.0);

    // ---- lightning: jagged branching bolts that leave the body and fly outwards
    float bolt = 0.0, boltCore = 0.0;
    float L = AP1.w;
    if (L > 0.02) {
        float ft = floor(time * 11.0);
        float flick = 0.55 + 0.45 * hash(vec2(floor(time * 44.0), seed));
        int nb = 2 + int(L * 4.0 + 0.5);
        vec2 P = vec2((uv.x - ctr.x) * asp, uv.y);       // aspect-corrected space
        float W1 = 0.0026 * ah;
        for (int b = 0; b < 7; b++) {
            if (b >= nb) break;
            vec2 hb = vec2(float(b) * 7.13 + seed, ft);
            if (hash(hb + 3.3) > 0.55 + 0.45 * L) continue;                // not every bolt fires every flash
            // origin: a point inside the body
            vec2 o = vec2(0.0);
            for (int c = 0; c < 5; c++) {
                vec2 r = hash2(hb + float(c) * 5.7);
                vec2 cand = vec2(ctr.x + (r.x - 0.5) * 0.3 * ah / asp, mix(footP.y, headP.y, 0.1 + 0.8 * r.y));
                o = cand;
                if (maskA(cand) > 0.5) break;
            }
            vec2 pos = vec2((o.x - ctr.x) * asp, o.y);
            float side = hash(hb + 9.1) > 0.5 ? 1.0 : -1.0;
            float ang = (hash(hb + 1.7) - 0.5) * 1.5 + (side > 0.0 ? 0.0 : 3.14159);
            float len = ah * (0.2 + 0.3 * hash(hb + 4.4));
            vec2 dirv = vec2(cos(ang), sin(ang));
            float dm = boltD(P, pos, dirv, len, hash(hb + 6.6) * 6.2832, side);
            boltCore = max(boltCore, smoothstep(W1 * 1.4, 0.0, dm) * 0.95);
            bolt = max(bolt, smoothstep(W1 * 7.0, 0.0, dm) * 0.9);
        }
        bolt *= flick; boltCore *= flick;
    }

    // ---- embers drifting up
    vec2 g = an(uv) * vec2(15.0, 9.0) + vec2(0.0, -time * 2.2);
    vec2 id = floor(g), f = fract(g);
    float rn = hash(id + seed);
    vec2 p = vec2(hash(id + 7.3), hash(id + 1.9)) * 0.6 + 0.2;
    float em = smoothstep(0.14, 0.0, length(f - p)) * step(0.93, rn) * smoothstep(0.03, 0.25, max(glow, tongues)) * outside;

    vec3 core = AP2.rgb;
    vec3 edge = AP3.rgb;
    vec3 hot = mix(core, vec3(1.0), 0.5 * (1.0 - darkK));   // dark auras stay dark (no pale outline)
    vec3 col = vec3(0.0);
    col += mix(edge, core, smoothstep(0.6, 1.0, heat) * 0.8) * tongues * 1.35;
    col += edge * pow(glow, 1.3) * 1.6 + core * pow(glow, 3.5) * 0.7;
    col += hot * rim * 1.15;
    col += edge * bolt * 1.4 + vec3(1.0) * boltCore * 1.8;
    col += hot * em * 1.4;

    col *= AP1.x * reg;
    float cov = (tongues * 1.35 + pow(glow, 1.3) * 1.6 + rim * 1.15 + bolt * 1.4 + boltCore * 1.8 + em * 1.4) * AP1.x * reg;
    fragColor = vec4(1.0 - exp(-col * 1.1), (1.0 - exp(-cov * 1.1)) * darkK);
}
