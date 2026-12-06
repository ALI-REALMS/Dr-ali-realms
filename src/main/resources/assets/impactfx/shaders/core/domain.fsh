#version 150
// Domain FX: replaces the sky (no sun, no clouds) and turns the ground into a reflective moving sea, with a black dome and a glowing ring.
uniform sampler2D Sampler0;   // colour of the finished world
uniform sampler2D Sampler1;   // depth of the finished world
uniform mat4 InvProj;
uniform mat4 InvView;
uniform mat4 Proj;
uniform mat4 View;
uniform vec4 D0;   // ground level (camera relative), mix, open, time
uniform vec4 D1;   // main colour rgb, cloud amount
uniform vec4 D2;   // dark colour rgb, wave strength
uniform vec4 D3;   // dome direction xyz, dome angular radius (radians)
uniform vec4 D4;   // ring size, glow, reflection strength, cloud ceiling (height above the ground that counts as sky)
uniform vec4 D5;   // ripple centre x, z (camera relative), ripple strength, wave speed
uniform vec4 D6;   // ring brightness, sky brightness, dome darkness, 0
in vec2 uv;
out vec4 fragColor;

float h3(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}
float vn3(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(mix(h3(i), h3(i + vec3(1, 0, 0)), f.x), mix(h3(i + vec3(0, 1, 0)), h3(i + vec3(1, 1, 0)), f.x), f.y);
    float b = mix(mix(h3(i + vec3(0, 0, 1)), h3(i + vec3(1, 0, 1)), f.x), mix(h3(i + vec3(0, 1, 1)), h3(i + vec3(1, 1, 1)), f.x), f.y);
    return mix(a, b, f.z);
}
float fbm3(vec3 p) {
    float a = 0.5, s = 0.0;
    for (int i = 0; i < 4; i++) { s += a * vn3(p); p *= 2.03; a *= 0.5; }
    return s;
}
float linDepth(float d) {
    vec4 v = InvProj * vec4(0.0, 0.0, d * 2.0 - 1.0, 1.0);
    return abs(v.z / v.w);
}
vec3 worldAt(vec2 u, float d) {
    vec4 v = InvProj * vec4(u * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
    v /= v.w;
    return (InvView * vec4(v.xyz, 1.0)).xyz;
}

// the sky: blurry stormy clouds in the main colour, the black dome and its glowing ring
vec3 sky(vec3 d) {
    float t = D0.w;
    vec3 col = D1.rgb, dark = D2.rgb;
    float h = clamp(d.y, 0.0, 1.0);
    vec3 horizon = mix(col, vec3(0.35, 0.8, 1.0), 0.55) * 1.1;
    vec3 top = mix(col, dark, 0.65);
    vec3 c = mix(horizon, top, pow(h, 0.45));

    // soft clouds
    vec2 q = d.xz / (abs(d.y) + 0.28);
    float n = fbm3(vec3(q * 0.9, t * 0.03));
    float n2 = fbm3(vec3(q * 0.45 + 7.0, t * 0.02));
    float dens = smoothstep(0.38, 0.8, n * 0.65 + n2 * 0.5) * D1.w * smoothstep(0.0, 0.35, h + 0.1);
    c = mix(c, dark * 0.35, dens * 0.85);
    c += col * 0.35 * smoothstep(0.55, 0.9, n2) * D1.w * 0.5;
    c *= D6.y;

    // dome + ring
    float ang = max(D3.w, 0.0005);
    float th = acos(clamp(dot(d, normalize(D3.xyz)), -1.0, 1.0));
    float r = th / ang;
    float rs = max(D4.x, 1.05);
    float inside = 1.0 - smoothstep(1.0, rs, r);
    vec3 white = vec3(1.0);
    vec3 glow = mix(col * 1.3, white, pow(inside, 0.55));
    float halo = (1.0 - smoothstep(0.9, rs + 0.06, r)) * D4.y;
    c = mix(c, glow, clamp(halo, 0.0, 1.0));
    float x = (r - rs) / (0.035 * rs);
    c += white * (exp(-x * x) * 1.1 + exp(-abs(r - rs) * 2.2) * 0.25) * D6.x * step(0.01, D0.z);
    c += col * exp(-max(r - rs, 0.0) * 1.6) * 0.35 * D4.y;
    if (r < 1.0) {
        float nz = sqrt(max(1.0 - r * r, 0.0));
        vec3 dc = mix(vec3(0.0), dark * 0.18, 1.0 - D6.z) + col * pow(1.0 - nz, 3.0) * 0.25;
        c = mix(dc, c, 0.0);
    }
    return c;
}

// water height field gradient (xz) : waves + rings that spread from the centre
vec2 waveGrad(vec2 p, float t, float far) {
    float s = D2.w * far;
    vec2 g = vec2(0.0);
    float sp = D5.w;
    vec2 k1 = vec2(0.31, 0.12), k2 = vec2(-0.22, 0.35), k3 = vec2(0.5, -0.4), k4 = vec2(-0.12, -0.6);
    g += k1 * cos(dot(k1, p) * 3.0 + t * 1.1 * sp) * 0.12;
    g += k2 * cos(dot(k2, p) * 3.7 + t * 1.5 * sp + 1.0) * 0.10;
    g += k3 * cos(dot(k3, p) * 5.3 - t * 1.9 * sp + 2.0) * 0.06;
    g += k4 * cos(dot(k4, p) * 7.1 + t * 2.3 * sp + 4.0) * 0.04;
    g *= s * 1.5;
    vec2 e = p - D5.xy;
    float dist = length(e) + 0.001;
    float ph = dist * 1.1 - t * 1.6 * sp;
    float env = exp(-dist * 0.045) * D5.z;
    g += (e / dist) * cos(ph) * 0.55 * env * far;
    float ph2 = dist * 2.6 - t * 2.4 * sp;
    g += (e / dist) * cos(ph2) * 0.25 * env * far;
    // micro ripples
    vec3 pp = vec3(p * 2.2, t * 0.7 * sp);
    float a = vn3(pp), bx = vn3(pp + vec3(0.37, 0.0, 0.0)), bz = vn3(pp + vec3(0.0, 0.37, 0.0));
    g += vec2(bx - a, bz - a) * 0.12 * s * far;
    return g;
}

void main() {
    vec4 sc = texture(Sampler0, uv);
    float depth = texture(Sampler1, uv).r;
    vec3 dirw = worldAt(uv, 0.99999);
    vec3 d = normalize(dirw);
    float gy = D0.x;
    bool above = gy < -0.001;

    vec3 pos = worldAt(uv, min(depth, 0.99999));
    bool isSky = depth >= 0.99999 || (d.y > 0.0 && pos.y > gy + D4.w);
    float dist = isSky ? 1.0e9 : length(pos);

    vec3 outc = sc.rgb;
    bool changed = false;

    if (above && d.y < -0.0004 && gy / d.y < dist) {
        float t = gy / d.y;
        vec3 P = d * t;
        float far = 1.0 / (1.0 + t * 0.012);
        vec2 g = waveGrad(P.xz, D0.w, far);
        vec3 N = normalize(vec3(-g.x, 1.0, -g.y));
        vec3 R = reflect(d, N);
        R.y = abs(R.y);
        float fres = pow(1.0 - clamp(dot(N, -d), 0.0, 1.0), 4.0);
        float F = clamp((0.4 + 0.6 * fres) * D4.z, 0.0, 1.0);

        vec3 refl = sky(R);

        // screen space reflection of what stands above the water (the character, blocks, ...)
        vec3 o = P + N * 0.02;
        float s = 0.15;
        for (int i = 0; i < 40; i++) {
            vec3 p = o + R * s;
            vec4 cl = Proj * (View * vec4(p, 1.0));

            if (cl.w <= 0.01) break;

            vec2 u = cl.xy / cl.w * 0.5 + 0.5;

            if (u.x < 0.0 || u.x > 1.0 || u.y < 0.0 || u.y > 1.0) break;

            float sd = texture(Sampler1, u).r;

            if (sd < 0.99999) {
                float sl = linDepth(sd);
                vec3 sp = worldAt(u, sd);

                if (cl.w > sl && cl.w - sl < 0.5 + 0.12 * sl && sp.y > gy + 0.04) {
                    float edge = smoothstep(0.0, 0.08, min(min(u.x, 1.0 - u.x), min(u.y, 1.0 - u.y)));
                    refl = mix(refl, texture(Sampler0, u).rgb, edge);
                    break;
                }
            }

            s *= 1.12;
        }

        vec3 deep = D2.rgb * 0.22 + D1.rgb * 0.06;
        vec3 wcol = mix(deep, refl, F);
        wcol += D1.rgb * 0.05 * smoothstep(0.7, 1.0, vn3(vec3(P.xz * 0.5, D0.w * 0.4)));
        float fog = 1.0 - exp(-t * 0.0025);
        wcol = mix(wcol, sky(normalize(vec3(d.x, 0.003, d.z))) * 0.9, fog * 0.5);
        outc = wcol;
        changed = true;
    } else if (isSky && d.y > -0.001) {
        outc = sky(d);
        changed = true;
    }

    if (changed) {
        outc = mix(sc.rgb, outc, clamp(D0.y, 0.0, 1.0));
    }

    fragColor = vec4(outc, 1.0);
}
