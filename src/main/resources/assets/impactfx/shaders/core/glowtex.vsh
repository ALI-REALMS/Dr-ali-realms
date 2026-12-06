#version 330

in vec3 Position;
in vec2 UV0;
in vec4 Color;

layout(std140) uniform GlowData {
    mat4 Proj;
};

out vec2 vUv;
out vec4 vColor;

void main() {
    gl_Position = Proj * vec4(Position, 1.0);
    vUv = UV0;
    vColor = Color;
}
