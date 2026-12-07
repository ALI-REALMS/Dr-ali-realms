#version 150

uniform sampler2D Sampler0;
uniform sampler2D DepthSampler;
uniform float AnchorDepth;
uniform vec4 DepthOptions;
uniform mat4 FromSourceClip;
uniform mat4 ToSourceClip;
in vec2 texCoord;
out vec4 fragColor;

float depthAt(vec2 uv) {
    if (DepthOptions.x < 0.5) return AnchorDepth;
    float depth = texture(DepthSampler, uv).r;
    if (depth > 0.999999) {
        vec2 size = 2.0 / vec2(textureSize(DepthSampler, 0));
        depth = min(min(texture(DepthSampler, uv + vec2(size.x, 0)).r,
                        texture(DepthSampler, uv - vec2(size.x, 0)).r),
                    min(texture(DepthSampler, uv + vec2(0, size.y)).r,
                        texture(DepthSampler, uv - vec2(0, size.y)).r));
    }
    return depth < 0.999999 ? depth : AnchorDepth;
}

void main() {
    vec2 uv = texCoord;
    if (DepthOptions.y > 0.5) {
        vec4 guess = ToSourceClip * vec4(texCoord * 2.0 - 1.0, AnchorDepth * 2.0 - 1.0, 1.0);
        if (guess.w <= 0.0) discard;
        uv = guess.xy / guess.w * 0.5 + 0.5;
        for (int i = 0; i < 2; i++) {
            vec4 mapped = FromSourceClip * vec4(uv * 2.0 - 1.0, depthAt(uv) * 2.0 - 1.0, 1.0);
            if (mapped.w <= 0.0) discard;
            uv += texCoord - (mapped.xy / mapped.w * 0.5 + 0.5);
        }
    }
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) discard;
    vec4 effect = texture(Sampler0, uv);
    if (max(effect.a, max(effect.r, max(effect.g, effect.b))) < 0.004) discard;
    float depth = depthAt(uv);
    if (DepthOptions.y > 0.5) {
        vec4 mapped = FromSourceClip * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
        if (mapped.w <= 0.0) discard;
        depth = mapped.z / mapped.w * 0.5 + 0.5;
    }
    gl_FragDepth = clamp(depth, 0.0, 1.0);
    fragColor = effect;
}
