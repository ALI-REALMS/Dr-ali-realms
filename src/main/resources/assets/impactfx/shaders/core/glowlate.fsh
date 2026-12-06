#version 150
uniform sampler2D Sampler1;   // depth of the finished picture
uniform float DepthOn;
in vec4 vertexColor;
out vec4 fragColor;
void main() {
    if (vertexColor.a <= 0.0) discard;
    // same as the depth test of the normal path: what lies behind the player / the world is hidden
    if (DepthOn > 0.5 && gl_FragCoord.z > texelFetch(Sampler1, ivec2(gl_FragCoord.xy), 0).r + 0.00001) discard;
    fragColor = vertexColor;
}
