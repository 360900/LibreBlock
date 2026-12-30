/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

#version 330 core
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 texel = 1.0 / InSize;
    vec4 center = texture(InSampler, texCoord);
    vec4 left = texture(InSampler, texCoord - vec2(texel.x, 0.0));
    vec4 right = texture(InSampler, texCoord + vec2(texel.x, 0.0));
    vec4 down = texture(InSampler, texCoord - vec2(0.0, texel.y));
    vec4 up = texture(InSampler, texCoord + vec2(0.0, texel.y));
    float alpha = min(1.0, abs(center.a - left.a) + abs(center.a - right.a) + abs(center.a - down.a) + abs(center.a - up.a));
    vec3 color = 0.2 * (center.rgb * center.a + left.rgb * left.a + right.rgb * right.a + down.rgb * down.a + up.rgb * up.a);
    fragColor = vec4(color, alpha);
}
