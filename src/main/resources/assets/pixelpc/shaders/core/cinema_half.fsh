#version 330

uniform sampler2D Sampler0;

in vec2 uv;
out vec4 fragColor;

// Linear sampling between four texels is their average: the next smaller level of the picture.
void main() {
    fragColor = texture(Sampler0, uv);
}
