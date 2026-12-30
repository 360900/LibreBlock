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
#include <minecraft:terrainglobals.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:fog.glsl>
#ifndef OIT_ALPHA_ONLY
#include <minecraft:sample_lightmap.glsl>
#endif
#ifndef MULTIDRAW_TERRAIN
#include <minecraft:chunksection.glsl>
#endif

#ifdef MULTIDRAW_TERRAIN
layout(location = 0) in ivec3 ChunkPosition;
layout(location = 1) in float ChunkVisibility;
layout(location = 2) in ivec2 BufferStartOffsets;
#endif

uniform usamplerBuffer TerrainVertexBuffer;
#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler2;
#endif

layout(location = 0) out float sphericalDistance;
layout(location = 1) out float cylindricalDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;
layout(location = 4) out float chunkVisibility;

float component(uint word, int index) {
    return float((word >> uint(8 * index)) & 0xFFu);
}

void main() {
    int face = gl_VertexIndex >> 2;
    int corner = gl_VertexIndex & 3;
    uvec4 record = texelFetch(TerrainVertexBuffer, BufferStartOffsets.x + face * PER_FACE_INCREMENT);
    uvec4 rest = texelFetch(TerrainVertexBuffer, BufferStartOffsets.x + face * PER_FACE_INCREMENT + 1);
    int baked = BufferStartOffsets.y + int(rest.y) * PER_BAKED_FACE_INCREMENT + corner * PER_BAKED_FACE_VERTEX_INCREMENT;
    vec4 place = uintBitsToFloat(texelFetch(TerrainVertexBuffer, baked));
    float v = uintBitsToFloat(texelFetch(TerrainVertexBuffer, baked + 1).x);

    vec3 section = (vec3(component(record.x, 0), component(record.x, 1), component(record.x, 2)) - 7.0) / 15.0 + place.xyz;
    vec3 position = section + vec3(ChunkPosition - CameraBlockPos) + CameraOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    sphericalDistance = fog_spherical_distance(position);
    cylindricalDistance = fog_cylindrical_distance(position);

    vec3 tint = vec3(component(record.y, 1), component(record.y, 2), component(record.y, 3)) / 255.0;
    vertexColor = vec4(tint * (component(record.z, corner) / 255.0), 1.0);
#ifndef OIT_ALPHA_ONLY
    uint light = (corner < 2 ? record.w : rest.x) >> uint(16 * (corner & 1));
    vertexColor *= sample_lightmap(Sampler2, vec2(component(light, 0), component(light, 1)) / 255.0);
#endif
    texCoord0 = vec2(place.w, v);
    chunkVisibility = mix(1.0, ChunkVisibility, clamp((length(position) - 16.0) / 16.0, 0.0, 1.0));
}
