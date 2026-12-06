#version 330

uniform sampler2D Sampler0;

in vec2 vUv;
in vec4 vColor;
out vec4 fragColor;

void main() {
    vec4 c = texture(Sampler0, vUv) * vColor;
    if (c.a < 0.003) {
        discard;
    }
    fragColor = c;
}
