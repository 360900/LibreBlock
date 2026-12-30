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
#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec3 Normal;
layout(location = 3) in float LineWidth;

layout(location = 0) out float sphericalDistance;
layout(location = 1) out float cylindricalDistance;
layout(location = 2) out vec4 vertexColor;

const float SHRINK = 1.0 - 1.0 / 256.0; // towards the camera, in front of what the line is on

void main() {
    vec4 start = ProjMat * vec4(SHRINK * (ModelViewMat * vec4(Position, 1.0)).xyz, 1.0);
    vec4 end = ProjMat * vec4(SHRINK * (ModelViewMat * vec4(Position + Normal, 1.0)).xyz, 1.0);
    vec3 from = start.xyz / start.w;
    vec3 to = end.xyz / end.w;
    vec2 direction = normalize((to.xy - from.xy) * ScreenSize);
    vec2 offset = vec2(-direction.y, direction.x) * LineWidth / ScreenSize;
    if (offset.x < 0.0) offset = -offset;
    if ((gl_VertexIndex & 1) != 0) offset = -offset;
    gl_Position = vec4((from + vec3(offset, 0.0)) * start.w, start.w);
    sphericalDistance = fog_spherical_distance(Position);
    cylindricalDistance = fog_cylindrical_distance(Position);
    vertexColor = Color;
}
