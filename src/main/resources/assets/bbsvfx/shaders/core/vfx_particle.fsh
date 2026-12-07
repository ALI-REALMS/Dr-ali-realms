#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 ProjMat;
uniform vec4 ColorModulator;
// Alpha cutoff, premultiplied alpha, one/one additive, and multiply.
uniform vec4 MaterialOptions;
uniform float BloomEmission;
// x = custom1 erosion threshold, y = erosion smoothness, z = texture lerp, w = erosion mode (0=off,1=alpha,2=rgb)
uniform vec4 ErosionParams;
// x = soft particles invRange (0 = off), y = soft near fade, z = cam fade invRange (0 = off), w = cam near fade
uniform vec4 FadeParams;

in vec2 texCoord0;
in vec4 vertexColor;
in float viewDepth;

out vec4 fragColor;

void main() {
    vec4 tex = texture(Sampler0, texCoord0);
    vec4 tint = vertexColor * ColorModulator;
    vec4 color = tex * tint;
    if (ErosionParams.w > 0.5) {
        float smoothSpan = max(ErosionParams.y, 0.001);
        float maskVal = (ErosionParams.w < 1.5) ? tex.a : max(tex.r, max(tex.g, tex.b));
        float eroded = clamp(smoothstep(ErosionParams.x, ErosionParams.x + smoothSpan, maskVal), 0.0, 1.0);
        if (ErosionParams.w < 1.5) {
            color.a = clamp(eroded * tint.a, 0.0, 1.0);
        } else {
            color.a = clamp(eroded * tex.a * tint.a, 0.0, 1.0);
            color.rgb = mix(tint.rgb, tint.rgb * eroded, ErosionParams.z);
        }
        if (ErosionParams.w < 1.5 && ErosionParams.z > 0.001) {
            color.rgb = mix(color.rgb, color.rgb * eroded, ErosionParams.z);
        }
    }
    if (FadeParams.z > 0.0) {
        color.a *= clamp((viewDepth - FadeParams.w) * FadeParams.z, 0.0, 1.0);
    }
    if (FadeParams.x > 0.0) {
        vec2 depthSize = vec2(textureSize(Sampler1, 0));
        if (depthSize.x > 0.5 && depthSize.y > 0.5) {
            vec2 screenUv = clamp(gl_FragCoord.xy / depthSize, vec2(0.0), vec2(1.0));
            float sceneD = texture(Sampler1, screenUv).r;
            if (sceneD < 0.9999) {
                float sceneNdc = sceneD * 2.0 - 1.0;
                float denom = sceneNdc + ProjMat[2][2];
                if (abs(denom) > 1e-5) {
                    float sceneZ = ProjMat[3][2] / denom;
                    float dz = max(0.0, sceneZ - viewDepth);
                    color.a *= clamp((dz - FadeParams.y) * FadeParams.x, 0.0, 1.0);
                }
            }
        }
    }
    if (color.a < MaterialOptions.x) {
        discard;
    }
    if (BloomEmission > 0.0) {
        vec3 linearEmissive = pow(max(color.rgb, vec3(0.0)), vec3(2.2)) * BloomEmission * color.a;
        float peak = max(linearEmissive.r, max(linearEmissive.g, linearEmissive.b));
        float contribution = smoothstep(0.15, 0.75, peak);
        fragColor = vec4(linearEmissive * contribution, 0.0);
        return;
    }
    if (MaterialOptions.y > 0.5 || MaterialOptions.w > 0.5) {
        color.rgb *= color.a;
    } else if (MaterialOptions.z > 0.5) {
        color.rgb *= tint.a;
    }
    fragColor = color;
}
