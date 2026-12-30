/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

#include <minecraft:animation_sprite.glsl>

layout(location = 0) out float progress;
layout(location = 1) out vec2 texCoord0;

const vec2 PLACES[6] = vec2[6](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(0.0, 1.0), vec2(0.0, 1.0), vec2(1.0, 0.0), vec2(1.0, 1.0));

void main() {
    vec2 place = PLACES[gl_VertexIndex & 7];
    gl_Position = ProjectionMatrix * SpriteMatrix * vec4(place, 0.0, 1.0);
    texCoord0 = place + (place * 2.0 - 1.0) * vec2(UPadding, VPadding);
    progress = float(gl_VertexIndex >> 3) / 1000.0;
}
