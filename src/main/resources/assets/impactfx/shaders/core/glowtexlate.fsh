#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;   // depth of the finished picture
uniform float DepthOn;
in vec2 texCoord0;
in vec4 vertexColor;
out vec4 fragColor;
void main() {
    vec4 c = texture(Sampler0, texCoord0) * vertexColor;
    if (c.a <= 0.003) discard;
    if (DepthOn > 0.5 && gl_FragCoord.z > texelFetch(Sampler1, ivec2(gl_FragCoord.xy), 0).r + 0.00001) discard;
    fragColor = c;
}
