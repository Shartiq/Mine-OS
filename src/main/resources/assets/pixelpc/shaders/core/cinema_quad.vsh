#version 330

out vec2 uv;

// One triangle that covers the whole target. Row 0 of the source stays row 0 of the result.
void main() {
    uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
}
