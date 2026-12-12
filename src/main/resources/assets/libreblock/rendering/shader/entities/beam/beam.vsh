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

layout (location = 0) in vec3 vinPosition;
layout (location = 1) in vec2 vinUV;
layout (location = 2) in vec3 vinNormal;
layout (location = 3) in float vinColor;

uniform mat4 uViewProjectionMatrix;
uniform vec3 uLight0Direction;
uniform vec3 uLight1Direction;

out vec3 finFragmentPosition;
out vec2 finBeamUV;
out lowp vec4 finFront;
out lowp vec4 finBack;

#include "libreblock:color"

float cardinal(vec3 normal) {
    return min(1.0f, (max(0.0f, dot(uLight0Direction, normal)) + max(0.0f, dot(uLight1Direction, normal))) * 0.6f + 0.4f);
}

// rendering/shaders-core rules 21 and 27: the vertex colour lit by the cardinal lights, for the front and the back face
void main() {
    gl_Position = uViewProjectionMatrix * vec4(vinPosition, 1.0f);
    finFragmentPosition = vinPosition;
    finBeamUV = vinUV;
    vec4 color = getRGBAColor(floatBitsToUint(vinColor));
    finFront = vec4(color.rgb * cardinal(vinNormal), color.a);
    finBack = vec4(color.rgb * cardinal(-vinNormal), color.a);
}
