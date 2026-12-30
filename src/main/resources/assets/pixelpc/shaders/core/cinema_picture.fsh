#version 330

uniform sampler2D Sampler0;
#ifdef PLANES
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
#endif

layout(std140) uniform Picture {
    // x: BT.709 matrix, y: full range, z: brightness, w: unused
    vec4 Mode;
};

in vec2 uv;
out vec4 fragColor;

void main() {
#ifdef PLANES
    float y = texture(Sampler0, uv).r;
    float u = texture(Sampler1, uv).r - 0.50196;
    float v = texture(Sampler2, uv).r - 0.50196;
    if (Mode.y < 0.5) {
        y = (y - 0.062745) * 1.164384;
        u *= 1.138393;
        v *= 1.138393;
    }
    vec3 color = Mode.x > 0.5
        ? vec3(y + 1.5748 * v, y - 0.187324 * u - 0.468124 * v, y + 1.8556 * u)
        : vec3(y + 1.402 * v, y - 0.344136 * u - 0.714136 * v, y + 1.772 * u);
#else
    // The browser paints BGRA.
    vec3 color = texture(Sampler0, uv).bgr;
#endif
    // Above 100 percent bright parts are compressed softly instead of being cut off.
    color = clamp(color, 0.0, 1.0) * Mode.z;
    if (Mode.z > 1.0) color = color * (1.0 + color / (Mode.z * Mode.z)) / (1.0 + color);
    fragColor = vec4(color, 1.0);
}
