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
uniform vec4 D7;   // type (0 sea, 1 eye), size, height, side
uniform vec4 D8;   // depth, jaggedness, keep radius, brightness
uniform vec4 D9;   // anchor y (camera relative), 0, 0, 0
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

    // light mist along the horizon
    float mist = exp(-pow(max(d.y, 0.0) * 5.0, 2.0)) * D6.w;
    c = mix(c, mix(horizon, vec3(0.8, 0.92, 1.0), 0.3) * D6.y, clamp(mist * 0.4, 0.0, 0.8));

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


// the change wave: the new world spreads from the source over the old one, with a glowing front
vec3 revealed(vec3 base, vec3 res, vec3 d) {
    float rv = D9.y;

    if (rv >= 0.999) {
        return res;
    }

    vec3 A = vec3(D5.x, D9.x, D5.y);
    float psi = acos(clamp(dot(d, normalize(A + vec3(0.0, 0.0001, 0.0))), -1.0, 1.0));
    float front = rv * 3.5;
    float m = rv <= 0.0 ? 0.0 : smoothstep(front, front - 0.14, psi);
    float edge = rv <= 0.0 ? 0.0 : exp(-pow((psi - front) / 0.045, 2.0)) + 0.35 * exp(-pow((psi - front) / 0.2, 2.0));
    vec3 b2 = base * (1.0 - 0.45 * exp(-max(psi - front, 0.0) * 2.5) * step(0.001, rv));
    vec3 o = mix(b2, res, m);
    o += (D1.rgb * 1.2 + 0.6) * edge * 1.2;
    return o;
}

// ---------------------------------------------------------------- eye domain
float hh2(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float vn2(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hh2(i), hh2(i + vec2(1, 0)), f.x), mix(hh2(i + vec2(0, 1)), hh2(i + vec2(1, 1)), f.x), f.y);
}
float fb2(vec2 p) {
    float a = 0.5, s = 0.0;
    for (int i = 0; i < 5; i++) { s += a * vn2(p); p = p * 2.02 + 3.1; a *= 0.5; }
    return s;
}
vec2 rot2(vec2 p, float a) { float c = cos(a), s = sin(a); return vec2(c * p.x - s * p.y, s * p.x + c * p.y); }

// one eye: lids (blink), iris that follows a gaze direction, lids hide the iris
float eyeShape(vec2 e, float scale, float lid, vec2 gaze, out float iris) {
    e /= scale;
    float L = 0.42, w = 0.2 * lid;
    float edgeY = w * (1.0 - (e.x * e.x) / (L * L));
    float inside = step(abs(e.x), L);
    float lens = exp(-pow((abs(e.y) - max(edgeY, 0.0)) / 0.014, 2.0)) * inside;
    float lensFill = smoothstep(0.0, 0.05, edgeY - abs(e.y)) * inside;
    vec2 g = gaze * vec2(0.17, 0.07);
    vec2 q = e - g;
    float r2 = length(q);
    float ang = atan(q.y, q.x);
    float ring = exp(-pow((r2 - 0.115) / 0.02, 2.0));
    float donut = smoothstep(0.13, 0.11, r2) * smoothstep(0.03, 0.055, r2);
    float spokes = 0.55 + 0.45 * sin(ang * 26.0);
    float pupil = smoothstep(0.045, 0.02, r2);
    float vis = smoothstep(0.0, 0.025, edgeY - abs(e.y)) * inside;
    iris = (donut * (0.7 + 0.5 * spokes) + ring * 1.2) * (1.0 - pupil) * vis;
    return lens * 1.3 + lensFill * 0.18;
}

vec3 eyeBg(vec2 q, float t, float open) {
    vec3 col = D1.rgb;
    float jag = D8.y;
    float r = length(q);
    float a = atan(q.y, q.x);
    float R = (0.75 + 0.1 * sin(t * 0.8)) * open;
    float spike = pow(abs(sin(a * 3.5 + t * 0.15)), 3.0) * 0.55 + pow(abs(sin(a * 7.0 - t * 0.2)), 5.0) * 0.25;
    float rough = (vn2(vec2(a * 5.0, t * 0.6)) - 0.5) * 0.5 + (vn2(vec2(a * 17.0, t * 1.3)) - 0.5) * 0.25;
    R *= 1.0 + jag * (spike * 1.25 + rough);
    // soft clouds inside and around
    float cl = fb2(q * 1.6 + vec2(t * 0.05, -t * 0.03));
    float fillm = smoothstep(R + 0.55, R - 0.25, r);
    vec3 c = col * fillm * (0.05 + 0.85 * cl * cl) * 0.8;
    c += col * exp(-max(r - R, 0.0) * 3.0) * 0.5 * fillm;
    // jagged edge
    c += (col * 0.6 + 0.6) * exp(-pow((r - R) / 0.03, 2.0)) * 1.2;
    // eyes
    float eSum = 0.0, iSum = 0.0;
    for (int i = 0; i < 11; i++) {
        float fi = float(i);
        float h1 = hh2(vec2(fi, 1.7)), h2 = hh2(vec2(fi, 5.3)), h3 = hh2(vec2(fi, 9.1));
        float big = (i == 0) ? 1.0 : 0.0;
        vec2 pos = (i == 0) ? vec2(0.15, 0.0) : rot2(vec2(0.42 + 0.5 * h1, 0.0), fi * 2.399 + h2);
        float sc2 = (i == 0) ? 1.5 : 0.45 + 0.6 * h3;
        float bt = t / (2.4 + 3.2 * h1) + h2;
        float ph = fract(bt);
        // blink: the lids close and open quickly now and then (some eyes blink twice)
        float lid = 1.0 - sin(clamp(ph / 0.1, 0.0, 1.0) * 3.14159) * step(ph, 0.1);
        float ph2 = fract(bt * 1.0 + 0.5);
        lid *= 1.0 - 0.9 * sin(clamp(ph2 / 0.07, 0.0, 1.0) * 3.14159) * step(ph2, 0.07) * step(0.5, h3);
        // gaze wanders and jumps
        float jt = floor(t * (0.5 + h1) + h2 * 10.0);
        vec2 jump = vec2(hh2(vec2(jt, fi)) - 0.5, hh2(vec2(fi, jt + 7.0)) - 0.5) * 2.0;
        float sm = smoothstep(0.0, 0.25, fract(t * (0.5 + h1) + h2 * 10.0));
        vec2 jumpPrev = vec2(hh2(vec2(jt - 1.0, fi)) - 0.5, hh2(vec2(fi, jt + 6.0)) - 0.5) * 2.0;
        vec2 gz = mix(jumpPrev, jump, sm) + 0.25 * vec2(sin(t * 1.3 + fi), cos(t * 1.1 + fi * 2.0));
        float ia = 0.0;
        float es = eyeShape(rot2(q - pos * open, (i == 0 ? 0.55 : (h2 - 0.5) * 1.6) + 0.05 * sin(t * 0.4 + fi)), sc2 * open + 0.001, lid, gz, ia);
        eSum += es;
        iSum += ia;
    }
    c += col * eSum * 1.0 + (col * 0.5 + 0.5) * iSum * 0.9;
    // lightning
    float l1 = 1.0 - abs(2.0 * fb2(q * 2.3 + vec2(0.0, t * 0.25)) - 1.0);
    float l2 = 1.0 - abs(2.0 * fb2(q * 4.1 + vec2(t * 0.3, 3.0)) - 1.0);
    float flick = 0.6 + 0.4 * step(0.35, vn2(vec2(floor(t * 10.0), 3.0)));
    float bolt = (pow(l1, 28.0) * 1.2 + pow(l2, 36.0) * 0.8) * flick;
    c += (col * 0.4 + 0.6) * bolt * smoothstep(R + 0.9, R - 0.2, r) * 1.2;
    c += col * 0.06 * D6.w * fb2(q * 0.8 + vec2(t * 0.03, 0.0));
    c *= D8.w;
    return 1.0 - exp(-c * 1.3);
}

// glow on the character: an aura around the body and two glowing eyes on the head (screen space, works with shader packs)
vec3 charGlow(vec3 A, vec2 pix, bool keep) {
    vec3 col = D1.rgb;
    vec3 hotc = col * 0.5 + 0.5;
    float asp = Proj[1][1] / max(Proj[0][0], 1e-4);
    vec4 fv = View * vec4(A, 1.0);
    vec4 hv = View * vec4(A + vec3(0.0, 1.8, 0.0), 1.0);

    if (fv.z > -0.05 || hv.z > -0.05) {
        return vec3(0.0);
    }

    vec4 fp = Proj * fv;
    vec4 hp = Proj * hv;
    vec2 f = fp.xy / fp.w * 0.5 + 0.5;
    vec2 h = hp.xy / hp.w * 0.5 + 0.5;
    float hs = max(abs(h.y - f.y), 0.02);
    // distance to the body segment (feet..head) in units of the body height
    vec2 a = vec2(f.x * asp, f.y), b = vec2(h.x * asp, h.y), p = vec2(pix.x * asp, pix.y);
    vec2 ab = b - a;
    float tt = clamp(dot(p - a, ab) / max(dot(ab, ab), 1e-6), 0.0, 1.0);
    float dd = length(p - (a + ab * tt)) / hs;
    float flick = 0.85 + 0.15 * sin(D0.w * 9.0 + pix.y * 40.0);
    float aura = (exp(-pow(dd / 0.16, 2.0)) * 0.9 + exp(-pow(dd / 0.42, 2.0)) * 0.5) * flick;
    vec3 g = (col * 0.9 + hotc * 0.25) * aura * (keep ? 0.3 : 0.9);

    // eyes: two bright slits on the head, a little apart in the view
    for (int i = 0; i < 2; i++) {
        float sx = (i == 0) ? -1.0 : 1.0;
        vec4 ev = hv + vec4(sx * 0.12, -0.18, 0.0, 0.0);
        vec4 ep = Proj * ev;
        vec2 e = ep.xy / ep.w * 0.5 + 0.5;
        float sz = max(0.5 * Proj[1][1] / (-ev.z) * 0.05, 0.0015);
        vec2 q = vec2((pix.x - e.x) * asp, pix.y - e.y) / sz;
        float core = exp(-(q.x * q.x * 0.35 + q.y * q.y * 3.0));
        float halo = exp(-(q.x * q.x * 0.04 + q.y * q.y * 0.25));
        g += hotc * core * 1.6 + col * halo * 0.5;
    }

    return g * D8.w * 1.1;
}

void eyeMain(vec4 sc, vec3 d, float depth, vec3 pos, float dist, bool isSky) {
    vec3 A = vec3(D5.x, D9.x, D5.y);
    vec3 nh = normalize(vec3(A.x, 0.0, A.z) + vec3(0.0001, 0.0, 0.0));
    vec3 right = vec3(nh.z, 0.0, -nh.x);
    vec3 C = A + nh * D8.x + right * D7.w + vec3(0.0, D7.z, 0.0);
    float dn = dot(d, nh);
    float tp = dn > 0.01 ? dot(C, nh) / dn : 1.0e9;
    // everything is hidden except the character itself: a body-sized column around the anchor
    bool keep = !isSky && dist < tp && length(pos.xz - A.xz) < min(D8.z, 1.1) && pos.y > D0.x + 0.03 && pos.y < A.y + 2.8;
    vec3 outc = sc.rgb;

    if (!keep) {
        vec3 col = vec3(0.0);

        if (dn > 0.01) {
            vec3 P = d * tp;
            vec2 q = vec2(dot(P - C, right), P.y - C.y) / max(D7.y, 0.01);
            col = eyeBg(q, D0.w, D0.z);
        }

        outc = mix(sc.rgb, col, clamp(D0.y, 0.0, 1.0));
    }

    outc += charGlow(A, uv, keep) * clamp(D0.y, 0.0, 1.0);
    fragColor = vec4(revealed(sc.rgb, outc, d), 1.0);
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

    if (D7.x > 0.5) {
        eyeMain(sc, d, depth, pos, dist, isSky);
        return;
    }

    vec3 outc = sc.rgb;
    bool changed = false;

    if (above && d.y < -0.0004 && gy / d.y < dist * 1.03 + 0.06) {   // tolerance: the ground itself must count as water at any distance (depth precision)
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
        float mp = fbm3(vec3(P.xz * 0.05, D0.w * 0.04));
        wcol += mix(D1.rgb, vec3(0.7, 0.9, 1.0), 0.4) * 0.5 * smoothstep(0.42, 0.78, mp) * D6.w * 0.45 * (1.0 - exp(-t * 0.03));
        float fog = 1.0 - exp(-t * 0.0025 * (1.0 + D6.w * 2.5));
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

    fragColor = vec4(revealed(sc.rgb, outc, d), 1.0);
}
