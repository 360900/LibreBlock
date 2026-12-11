/*
 * LibreBlock
 * Copyright (C) 2020 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

#version 330

layout (points) in;
layout (triangle_strip, max_vertices = 4) out;

uniform mat4 uViewProjectionMatrix;

out vec4 finTintColor;
out vec3 finFragmentPosition;

in Vertex
{
    vec3 right;
    vec3 up;
    vec2 minUV;
    vec2 maxUV;
    flat uint array; flat float layer;

    vec4 tintColor;
} ginVertex[];


#include "libreblock:tint"
#include "libreblock:animation"


void emit(float a, float b, vec2 uv) {
    finFragmentPosition = gl_in[0].gl_Position.xyz + ginVertex[0].right * a + ginVertex[0].up * b;

    gl_Position = uViewProjectionMatrix * vec4(finFragmentPosition, 1.0f);
    finTextureUV = uv;

    EmitVertex();
}

void main() {
    finTintColor = ginVertex[0].tintColor;
    finTextureArray = ginVertex[0].array;
    finTextureLayer = ginVertex[0].layer;

    vec2 minUV = ginVertex[0].minUV;
    vec2 maxUV = ginVertex[0].maxUV;

    emit(1.0f, -1.0f, vec2(maxUV.x, maxUV.y));
    emit(1.0f, 1.0f, vec2(maxUV.x, minUV.y));
    emit(-1.0f, -1.0f, vec2(minUV.x, maxUV.y));
    emit(-1.0f, 1.0f, vec2(minUV.x, minUV.y));

    EndPrimitive();
}
