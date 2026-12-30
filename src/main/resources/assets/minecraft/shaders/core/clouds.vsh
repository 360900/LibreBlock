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

layout(std140) uniform CloudInfo {
    vec4 CloudColor;
    vec3 CloudOffset;
    vec3 CellSize;
};

uniform isamplerBuffer CloudFaces;

layout(location = 0) out float sphericalDistance;
layout(location = 1) out vec4 vertexColor;

// down, up, north, south, west, east
const vec3 CORNERS[24] = vec3[24](
    vec3(1.0, 0.0, 0.0), vec3(1.0, 0.0, 1.0), vec3(0.0, 0.0, 1.0), vec3(0.0, 0.0, 0.0),
    vec3(0.0, 1.0, 0.0), vec3(0.0, 1.0, 1.0), vec3(1.0, 1.0, 1.0), vec3(1.0, 1.0, 0.0),
    vec3(0.0, 0.0, 0.0), vec3(0.0, 1.0, 0.0), vec3(1.0, 1.0, 0.0), vec3(1.0, 0.0, 0.0),
    vec3(1.0, 0.0, 1.0), vec3(1.0, 1.0, 1.0), vec3(0.0, 1.0, 1.0), vec3(0.0, 0.0, 1.0),
    vec3(0.0, 0.0, 1.0), vec3(0.0, 1.0, 1.0), vec3(0.0, 1.0, 0.0), vec3(0.0, 0.0, 0.0),
    vec3(1.0, 0.0, 0.0), vec3(1.0, 1.0, 0.0), vec3(1.0, 1.0, 1.0), vec3(1.0, 0.0, 1.0)
);
const float SHADES[6] = float[6](0.7, 1.0, 0.8, 0.8, 0.9, 0.9);

const int INSIDE = 1 << 4;
const int TOP_COLOR = 1 << 5;

void main() {
    int face = (gl_VertexIndex / 4) * 3;
    int corner = gl_VertexIndex & 3;
    int cellX = texelFetch(CloudFaces, face).r;
    int cellZ = texelFetch(CloudFaces, face + 1).r;
    int flags = texelFetch(CloudFaces, face + 2).r;
    int direction = flags & 7;
    if ((flags & INSIDE) != 0) corner = 3 - corner;
    vec3 cell = vec3(float((cellX << 1) | ((flags >> 7) & 1)), 0.0, float((cellZ << 1) | ((flags >> 6) & 1)));
    vec3 position = (CORNERS[direction * 4 + corner] + cell) * CellSize + CloudOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    sphericalDistance = fog_spherical_distance(position);
    float shade = (flags & TOP_COLOR) != 0 ? SHADES[1] : SHADES[direction];
    vertexColor = vec4(CloudColor.rgb * shade, CloudColor.a);
}
