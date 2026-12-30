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
uniform sampler2D BlurSampler;

layout(std140) uniform SpiderConfig {
    vec4 Scissor;
    vec4 Vignette;
};

layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec2 scaledCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 blur = texture(BlurSampler, texCoord);
    vec2 e = scaledCoord;
    vec4 color = texture(InSampler, e);
    if (e.x < Scissor.x || e.y < Scissor.y || e.x > Scissor.z || e.y > Scissor.w) color = blur;
    if (e.x < Vignette.x) color = mix(blur, color, (Scissor.x - e.x) / (Scissor.x - Vignette.x));
    if (e.y < Vignette.y) color = mix(blur, color, (Scissor.y - e.y) / (Scissor.y - Vignette.y));
    if (e.x > Vignette.z) color = mix(blur, color, (Scissor.z - e.x) / (Scissor.z - Vignette.z));
    if (e.y > Vignette.w) color = mix(blur, color, (Scissor.w - e.y) / (Scissor.w - Vignette.w));
    fragColor = vec4(color.rgb, 1.0);
}
