#version 150
// Character dissolve (Power FX types 8-10): works on the REAL silhouette of ONE actor (depth got nearer while BBS drew the actors,
// clipped to that actor's body column). Dissolved parts are replaced by the scene as it was before the actors were drawn, so nothing
// else in the picture (other effects, world, other characters) is touched except at those pixels.
uniform sampler2D Sampler0;   // depth before the actors were drawn
uniform sampler2D Sampler1;   // depth after
uniform sampler2D Sampler2;   // colour before the actors were drawn
uniform sampler2D Sampler3;   // colour after the actors and the film effects (still without rain / weather)
uniform sampler2D Sampler4;   // colour before the screen effects (aura...) drawn last
uniform sampler2D Sampler5;   // colour after them
uniform sampler2D Sampler6;   // colour of the actors, before any effect of the film was drawn
uniform mat4 InvProj;
uniform mat4 InvView;
uniform vec4 DP0;   // actor position (camera relative), actor height
uniform vec4 DP1;   // mode (0 top-down, 1 slice, 2 hologram), amount 0..1, edge width, noise scale
uniform vec4 DP2;   // edge rgb, brightness
uniform vec4 DP3;   // core rgb, time
uniform vec4 DP5;   // void amount (Matrix void black), restore actors (1 = put the real character back over a black void), depth pass flag
uniform vec4 DP4;   // count (slices / scan lines), seed, body half width, noise strength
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
    for (int i = 0; i < 3; i++) { s += a * vn3(p); p *= 2.03; a *= 0.5; }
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

bool actorPxG = false;
float gmaskG = 1.0;   // shader packs: fades the edge glow out with the distance from the body shape (it must not smear past the character)

void body() {
    float b = texture(Sampler1, uv).r;
    float H = max(DP0.w, 0.2);
    float R = max(DP4.z * 2.2, 0.9);

    // shader packs (DP5.w = 1): there is no picture from before the actors and no before/after depth. Sampler1 is the depth of the
    // finished image and Sampler2 its colour: the character is the surface of the scene inside its body column, and what it
    // hides is replaced by the background right beside the body (same row)
    bool irisMode = DP5.w > 0.5;
    vec3 w = worldAt(uv, min(b, 0.99999)) - DP0.xyz;
    bool real = b < 0.99999 && length(w.xz) <= R && w.y >= -0.35 && w.y <= H * 1.5 + 0.35;
    bool actorPx = false;
    vec3 irisBg = vec3(0.0);
    if (irisMode) {
        // where the actor is on screen (needs no depth): feet and head projected, so the body shape can be drawn directly
        mat4 Pm = inverse(InvProj);
        mat4 Vm = inverse(InvView);
        vec4 fv = Vm * vec4(DP0.xyz, 1.0);
        vec4 hv = Vm * vec4(DP0.xyz + vec3(0.0, H, 0.0), 1.0);
        vec4 cv = Vm * vec4(DP0.xyz + vec3(0.0, H * 0.5, 0.0), 1.0);
        vec4 fp = Pm * fv;
        vec4 hp = Pm * hv;
        if (fp.w <= 0.0 || hp.w <= 0.0) discard;
        vec2 footUv = fp.xy / fp.w * 0.5 + 0.5;
        vec2 headUv = hp.xy / hp.w * 0.5 + 0.5;
        vec2 ctr = (footUv + headUv) * 0.5;
        float ah = max(abs(headUv.y - footUv.y), 0.02);
        float asp = InvProj[0][0] / max(abs(InvProj[1][1]), 1e-5);
        float expect = abs(cv.z);
        float cd = texture(Sampler1, clamp(ctr, vec2(0.001), vec2(0.999))).r;
        bool depthOk = cd < 0.99999 && abs(linDepth(cd) - expect) < 1.2;
        float shapeV = 0.0;
        {
            vec2 gd = vec2((uv.x - ctr.x) * asp, uv.y - ctr.y);
            float gt = length((gd - vec2(0.0, 0.07 * ah)) / vec2(0.25 * ah, 0.24 * ah));
            float gh = length((gd - vec2(0.0, 0.39 * ah)) / vec2(0.135 * ah, 0.135 * ah));
            float gl = length((gd - vec2(0.0, -0.27 * ah)) / vec2(0.135 * ah, 0.26 * ah));
            shapeV = min(gt, min(gh, gl));
            gmaskG = 1.0 - smoothstep(1.0, 1.25, shapeV);
        }
        float ld = expect;
        if (depthOk) {
            // the real surface of the finished image inside the body column
            real = b < 0.99999 && length(w.xz) < max(DP4.z * 1.6, 0.55) && w.y > 0.08 && w.y < H * 1.1 + 0.1;
            // shader packs: never outside the body shape on the screen (the depth of a pack can be off and paint a wide band)
            real = real && shapeV < 1.3;
            ld = max(linDepth(b), 0.05);
        } else {
            // no usable depth (shader pack): the body shape drawn straight in screen space
            vec2 dd = vec2((uv.x - ctr.x) * asp, uv.y - ctr.y);
            float torso = length((dd - vec2(0.0, 0.07 * ah)) / vec2(0.25 * ah, 0.24 * ah));
            float head = length((dd - vec2(0.0, 0.39 * ah)) / vec2(0.135 * ah, 0.135 * ah));
            float legs = length((dd - vec2(0.0, -0.27 * ah)) / vec2(0.135 * ah, 0.26 * ah));
            real = torso < 1.0 || head < 1.0 || legs < 1.0;
            float hh = (uv.y - footUv.y) / max(headUv.y - footUv.y, 1e-4);
            w = vec3(dd.x * H / ah, clamp(hh, -0.2, 1.3) * H, 0.0);
        }
        if (!real) discard;
        actorPx = true;
        float side = (uv.x >= ctr.x) ? 1.0 : -1.0;
        float sh = 0.5 / (ld * max(abs(InvProj[0][0]), 1e-4)) * max(DP4.z * 2.4, 0.9);
        irisBg = texture(Sampler2, clamp(uv + vec2(side * sh, 0.0), vec2(0.001), vec2(0.999))).rgb;
    } else if (real) {
        float a = texture(Sampler0, uv).r;
        float la = linDepth(a), lb = linDepth(b);
        actorPx = la - lb > 0.02 + 0.004 * lb;
        bool groundPx = w.y < 0.3 && length(w.xz) < max(DP4.z * 2.0, 0.85);
        real = actorPx || groundPx;
    }

    // 2) everything else that was painted around the character (aura, glow, particles of other effects, even over the sky):
    //    the point of the view ray that is closest to the character decides, so the whole halo goes with the body
    if (!real && !irisMode) {
        vec3 dir = normalize(worldAt(uv, 0.9));
        vec3 c = DP0.xyz + vec3(0.0, H * 0.5, 0.0);
        vec3 q = dir * max(dot(c, dir), 0.0);
        w = q - DP0.xyz;
        if (length(w.xz) > max(DP4.z * 5.0, 1.8) || w.y < -0.6 || w.y > H * 1.5 + 0.6) discard;
    }
    bool soft = !actorPx;
    actorPxG = actorPx;

    vec3 bg = irisMode ? irisBg : texture(Sampler2, uv).rgb;
    if (!real && !irisMode) {
        // only pixels that an effect really painted (rain, clouds and the world stay): film effects differ between the
        // picture before the actors and the one after them, the screen effects between the last two pictures
        bool fxLast = max(max(abs(texture(Sampler5, uv).r - texture(Sampler4, uv).r), abs(texture(Sampler5, uv).g - texture(Sampler4, uv).g)),
                          abs(texture(Sampler5, uv).b - texture(Sampler4, uv).b)) > 0.015;
        vec3 dp = abs(texture(Sampler3, uv).rgb - bg);
        bool fxFilm = max(dp.r, max(dp.g, dp.b)) > 0.015;
        if (!fxLast && !fxFilm) discard;
        if (fxLast) bg = texture(Sampler4, uv).rgb;
    }
    bg = mix(bg, vec3(0.0, 0.012, 0.0), DP5.x);
    float mode = DP1.x;
    float amt = clamp(DP1.y, 0.0, 1.0);
    float ew = DP1.z;
    vec3 edgeC = DP2.rgb * DP2.a;
    vec3 coreC = DP3.rgb * DP2.a;
    float time = DP3.w;
    float h = w.y / H;                                   // 0 feet .. 1 head
    float n = fbm3(w * DP1.w + DP4.y * 7.13);            // noise glued to the actor

    if (amt <= 0.0005) {
        if (DP5.y > 0.5 && actorPx) { fragColor = vec4(0.0); return; }
        discard;
    }

    if (mode < 0.5) {
        // top-down: the dissolve line sweeps from above the head down to below the feet, torn by noise
        float line = mix(1.12 + DP4.w, -0.12 - DP4.w, amt);
        float d = h - line + (n - 0.5) * DP4.w * 2.0;
        if (d > 0.0) { fragColor = vec4(bg, 1.0); return; }
        if (soft) discard;
        float e = 1.0 - smoothstep(0.0, ew, -d);
        float hot = 1.0 - smoothstep(0.0, ew * 0.35, -d);
        fragColor = vec4(edgeC * e * e + coreC * hot * 0.8, 0.0);
        return;
    }

    if (mode < 1.5) {
        // slices: the body is cut into horizontal slices that shrink to a glowing line and vanish one after another
        float N = max(DP4.x, 2.0);
        float hs = h * N + (n - 0.5) * DP4.w * 4.0;
        float si = floor(hs);
        float fy = fract(hs);
        float off = h3(vec3(si, DP4.y, 3.7)) * 0.5;
        float p = clamp((amt - off * 0.5) / 0.5, 0.0, 1.0);
        float gap = 0.12 * smoothstep(0.0, 0.2, amt);
        float hh = 0.5 * (1.0 - p) * (1.0 - gap);
        float d = abs(fy - 0.5) - hh;
        if (d > 0.0) { fragColor = vec4(bg, 1.0); return; }
        if (soft) discard;
        float e = 1.0 - smoothstep(0.0, ew * N * 0.25, -d);
        float hot = 1.0 - smoothstep(0.0, ew * N * 0.09, -d);
        fragColor = vec4(edgeC * e * e + coreC * hot * 0.8, 0.0);
        return;
    }

    // hologram: scan lines + dropped blocks, the body turns into a see-through tinted projection and fades out
    float holo = smoothstep(0.0, 0.4, amt);
    float fade = 1.0 - smoothstep(0.55, 1.0, amt);
    float sl = 0.5 + 0.5 * sin(h * DP4.x * 6.2831 - time * 6.0);
    float scan = smoothstep(0.55, 0.95, sl);
    float ang = atan(w.z, w.x) / 6.2831 + 0.5;
    vec2 cell = floor(vec2(ang * 10.0, h * 18.0));
    float drop = step(h3(vec3(cell, floor(time * 7.0) + DP4.y)), amt * 0.9);
    float t = clamp(holo * 0.55 + scan * 0.25 * holo + drop * 0.9, 0.0, 1.0);
    t = max(t, 1.0 - fade);
    if (soft && t < 0.99) discard;
    float tintW = (1.0 - t) * holo * 0.6;
    vec3 glowC = edgeC * (scan * 0.7 + 0.15) * holo * fade + coreC * drop * 0.0;
    fragColor = vec4(bg * t + coreC * 0.5 * tintW + glowC * (1.0 - t), clamp(t + tintW, 0.0, 1.0));
}

void main() {
    body();
    bool gone = fragColor.a >= 0.99;
    if (fragColor.a < 0.01) { fragColor.rgb *= gmaskG; }
    if (DP5.z > 0.5) {
        // depth pass: only the parts that vanished, they stop counting as character for the other passes (Impact FX, aura)
        if (!gone) discard;
        gl_FragDepth = texture(Sampler1, uv).r;
        fragColor = vec4(0.0);
        return;
    }
    if (DP5.y > 0.5 && actorPxG && !gone) {
        // Matrix void: the real character stays over the black void (what is not dissolved yet)
        vec3 cp = texture(Sampler6, uv).rgb;
        fragColor = vec4(fragColor.rgb + cp * (1.0 - fragColor.a), 1.0);
    }
    gl_FragDepth = gl_FragCoord.z;
}
