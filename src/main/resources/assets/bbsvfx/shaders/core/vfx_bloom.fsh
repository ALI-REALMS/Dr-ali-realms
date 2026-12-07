#version 150

uniform sampler2D Sampler0;
// xy = sampling offsets, z = pass, w = intensity.
uniform vec4 BloomPass;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 color;
    vec2 stepSize = BloomPass.xy;
    if (BloomPass.z < 0.5) {
        color = 0.25 * (texture(Sampler0, texCoord + stepSize).rgb
            + texture(Sampler0, texCoord - stepSize).rgb
            + texture(Sampler0, texCoord + vec2(stepSize.x, -stepSize.y)).rgb
            + texture(Sampler0, texCoord + vec2(-stepSize.x, stepSize.y)).rgb);
    } else if (BloomPass.z < 1.5) {
        color = texture(Sampler0, texCoord).rgb * 0.227027;
        color += (texture(Sampler0, texCoord + stepSize * 1.384615).rgb
            + texture(Sampler0, texCoord - stepSize * 1.384615).rgb) * 0.316216;
        color += (texture(Sampler0, texCoord + stepSize * 3.230769).rgb
            + texture(Sampler0, texCoord - stepSize * 3.230769).rgb) * 0.070270;
    } else {
        color = texture(Sampler0, texCoord).rgb;
        float peak = max(color.r, max(color.g, color.b));
        color = pow(max(color / (1.0 + peak), vec3(0.0)), vec3(0.65)) * BloomPass.w;
    }
    fragColor = vec4(color, 0.0);
}
