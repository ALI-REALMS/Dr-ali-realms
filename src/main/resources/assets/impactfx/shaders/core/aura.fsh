#version 150
// Body aura: flames, glow, outline, lightning and embers that hug the REAL silhouette of the characters
// (mask = depth got nearer while BBS drew the film actors), limited to the area around one actor.
uniform sampler2D Sampler0;   // depth before the actors were drawn
uniform sampler2D Sampler1;   // depth after
uniform mat4 InvProj;
uniform vec4 AP0;   // foot.xy, head.xy (uv)
uniform vec4 AP1;   // brightness*envelope, speed, flame scale, lightning amount
uniform vec4 AP2;   // core rgb, time
uniform vec4 AP3;   // edge rgb, seed
uniform vec4 AP4;   // texel w, texel h, aspect, glow width
in vec2 uv;
out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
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

vec2 ctr;
float ah;       // actor height on screen (uv)
float asp;

float regionAt(vec2 u) {
    vec2 d = vec2((u.x - ctr.x) * asp, u.y - ctr.y);
    vec2 rr = vec2(ah * 0.75, ah * 1.25);
    return 1.0 - smoothstep(0.8, 1.0, length(d / rr));
}
float maskA(vec2 u) {
    float r = regionAt(u);
    if (r <= 0.01) return 0.0;
    float a = texture(Sampler0, u).r;
    float b = texture(Sampler1, u).r;
    if (b >= 0.99999) return 0.0;
    float la = linDepth(a), lb = linDepth(b);
    return (la - lb > 0.02 + 0.004 * lb) ? 1.0 : 0.0;
}

void main() {
    asp = AP4.z;
    ctr = (AP0.xy + AP0.zw) * 0.5;
    ah = max(abs(AP0.w - AP0.y), 0.02);

    float reg = regionAt(uv);
    if (reg <= 0.001) discard;

    float time = AP2.w;
    float seed = AP3.w;
    vec2 k = vec2(1.0 / asp, 1.0);
    float m0 = maskA(uv);
    float outside = 1.0 - m0;

    // outline + soft glow hugging the silhouette
    float rimW = 0.012 * ah;
    float gw = AP4.w * 0.09 * ah;
    float rim = 0.0, glow = 0.0;
    for (int j = 0; j < 8; j++) {
        float an = float(j) * 0.785398;
        vec2 dv = vec2(cos(an), sin(an)) * k;
        rim = max(rim, maskA(uv + dv * rimW));
        glow += maskA(uv + dv * gw * 0.5) + maskA(uv + dv * gw) + maskA(uv + dv * gw * 1.8);
    }
    glow /= 24.0;
    rim *= outside;
    glow *= outside;

    // flames: the silhouette smeared upwards, torn by noise, swaying sideways
    float FH = AP1.z * 0.45 * ah;
    float fl = 0.0;
    for (int i = 0; i < 14; i++) {
        float t = (float(i) + 0.5) / 14.0;
        float sway = (fbm(vec2(uv.x * asp * 9.0 + seed, uv.y * 5.0 - time * 1.6)) - 0.5) * 0.35 * t * ah;
        float m = maskA(uv - vec2(sway / asp, t * FH));
        fl = max(fl, m * (1.0 - t));
    }
    float n = fbm(vec2(uv.x * asp * 18.0 + seed * 1.7, uv.y * 13.0 - time * 2.8));
    float flames = clamp((fl - 0.18 + (n - 0.5) * 0.85) * 2.6, 0.0, 1.0) * outside;

    // lightning crackling around the body
    float bolt = 0.0;
    float L = AP1.w;
    if (L > 0.01) {
        float ft = floor(time * 13.0);
        float on = step(1.0 - 0.55 * L, hash(vec2(ft, seed)));
        vec2 q = uv * vec2(asp, 1.0) * 26.0 + vec2(hash(vec2(ft, 3.1)), hash(vec2(ft, 7.7))) * 40.0;
        float r = abs(fbm(q) - 0.5);
        bolt = smoothstep(0.022, 0.0, r) * on * smoothstep(0.02, 0.2, glow + flames * 0.3) * (1.0 - smoothstep(0.5, 0.85, glow)) * outside;
    }

    // embers drifting up
    vec2 g = uv * vec2(asp, 1.0) * vec2(34.0, 22.0) + vec2(0.0, -time * 2.4);
    vec2 id = floor(g), f = fract(g);
    float rn = hash(id + seed);
    vec2 p = vec2(hash(id + 7.3), hash(id + 1.9)) * 0.6 + 0.2;
    float em = smoothstep(0.16, 0.0, length(f - p)) * step(0.9, rn) * smoothstep(0.03, 0.25, max(glow, flames)) * outside;

    vec3 core = AP2.rgb;
    vec3 edge = AP3.rgb;
    vec3 hot = mix(core, vec3(1.0), 0.55);
    vec3 col = vec3(0.0);
    col += mix(edge, core, smoothstep(0.15, 0.8, fl)) * flames * 1.25;
    col += edge * glow * 1.4;
    col += hot * rim * 1.8;
    col += mix(hot, vec3(1.0), 0.5) * bolt * 2.0;
    col += hot * em * 1.5;

    fragColor = vec4(col * AP1.x * reg, 1.0);
}
