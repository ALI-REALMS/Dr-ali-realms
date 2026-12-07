#version 150

out vec2 texCoord;

void main() {
    // An oversized triangle covers the viewport without an internal edge.
    texCoord = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(texCoord * 2.0 - 1.0, 0.0, 1.0);
}
