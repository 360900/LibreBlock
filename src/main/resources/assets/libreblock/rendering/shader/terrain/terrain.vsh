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

// rendering/shaders-core statement 25: no vertex attributes, vertices decode from the terrain texel buffer by vertex index (face = id >> 2, corner = id & 3)

uniform usamplerBuffer uTerrainBuffer;

// Terrain uniform; LibreBlock keeps the view-projection matrix (relative to its world offset) in the model-view slot and samples texture arrays, which know their own size
layout(std140) uniform uTerrain {
    mat4 uTerrainMatrix;
    ivec2 uAtlasSize;
};

// Chunk section values of each draw (multidraw mode): two texels at draw index × 2, ivec3 origin relative to LibreBlock's world offset and float visibility, then the starts of the face records and of the baked-quad table
uniform usamplerBuffer uSectionBuffer;
uniform int uSectionBase;

uniform vec3 uCameraPosition;

out vec3 finFragmentPosition;
out float finFogSpherical;
out float finFogCylindrical;
out float finFade;

#include "libreblock:tint"
#include "libreblock:light"
#include "libreblock:animation"

float terrain_unpack(uint value) {
    return (float(value & 0xFFu) - 7.0f) / 15.0f;
}

void main() {
    int draw = (uSectionBase + (gl_VertexID >> 20)) * 2;
    uvec4 section = texelFetch(uSectionBuffer, draw);
    uvec4 offsets = texelFetch(uSectionBuffer, draw + 1);
    int vertex = gl_VertexID & 0xFFFFF;
    int face = vertex >> 2;
    int corner = vertex & 3;
    int record = int(offsets.x) + face * 2;
    uvec4 first = texelFetch(uTerrainBuffer, record);
    uvec4 second = texelFetch(uTerrainBuffer, record + 1);
    int quad = int(offsets.y) + int(second.y) * 8 + corner * 2;
    uvec4 position = texelFetch(uTerrainBuffer, quad);
    uvec4 extra = texelFetch(uTerrainBuffer, quad + 1);

    vec3 block = vec3(terrain_unpack(first.x), terrain_unpack(first.x >> 8u), terrain_unpack(first.x >> 16u));
    vec3 world = block + uintBitsToFloat(position.xyz) + vec3(ivec3(section.xyz));
    gl_Position = uTerrainMatrix * vec4(world, 1.0f);
    finFragmentPosition = world;
    vec3 fogPosition = world - uCameraPosition;
    finFogSpherical = length(fogPosition);
    finFogCylindrical = max(length(fogPosition.xz), abs(fogPosition.y));
    finFade = mix(1.0f, uintBitsToFloat(section.w), clamp((length(world - uCameraPosition) - 16.0f) / 16.0f, 0.0f, 1.0f));

    float brightness = float((first.z >> (uint(corner) * 8u)) & 0xFFu) / 255.0f;
    uint light = ((corner < 2) ? first.w : second.x) >> (uint(corner & 1) * 16u);
    vec3 tint = vec3(float((first.y >> 8u) & 0xFFu), float((first.y >> 16u) & 0xFFu), float(first.y >> 24u)) / 255.0f;
    finTintColor = vec4(tint * brightness, 1.0f) * getLight(float(light & 0xFFu), float((light >> 8u) & 0xFFu));

    setTexture(vec2(uintBitsToFloat(position.w), uintBitsToFloat(extra.x)), extra.y);
}
