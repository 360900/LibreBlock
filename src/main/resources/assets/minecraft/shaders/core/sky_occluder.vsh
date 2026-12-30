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

#include <minecraft:projection.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:fullscreen_triangle.glsl>

layout(location = 0) out vec3 direction;

void main() {
    vec2 position = fullscreen_triangle_position();
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    const float FAR = 0.0;
#else
    const float FAR = -1.0;
#endif
    gl_Position = vec4(position, FAR, 1.0);
    mat4 unproject = inverse(ProjMat);
    vec4 near = unproject * vec4(position, 1.0, 1.0);
    vec4 far = unproject * vec4(position, FAR, 1.0);
    direction = transpose(mat3(ModelViewMat)) * (far.xyz / far.w - near.xyz / near.w);
}
