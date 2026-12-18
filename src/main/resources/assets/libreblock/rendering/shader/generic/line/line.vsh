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
layout (location = 1) in vec3 vinDirection;
layout (location = 2) in float vinSide;
layout (location = 3) in float vinWidth;
layout (location = 4) in float vinColor;

uniform mat4 uViewMatrix;
uniform mat4 uProjectionMatrix;
uniform vec2 uScreenSize;
uniform float uLineWidth;
uniform float uViewScale;
uniform bool uOrthographic;

out vec3 finFragmentPosition;
out vec4 finColor;

#include "libreblock:color"

// view-space clip plane of world lines (rendering/shaders-core 38), mirrored by LineProjection
#define CLIP_Z -0.05f

void main() {
    finFragmentPosition = vinPosition;
    finColor = getRGBAColor(floatBitsToUint(vinColor));
    vec3 position = (uViewMatrix * vec4(vinPosition, 1.0f)).xyz;
    vec3 along = mat3(uViewMatrix) * vinDirection;
    if (uOrthographic) {
        position.z += 1.0f / 512.0f;
    } else {
        position *= LAYERING;
        along *= LAYERING;
    }
    position *= uViewScale;
    along *= uViewScale;
    if (position.z > CLIP_Z) {
        if (along.z == 0.0f) {
            gl_Position = vec4(2.0f, 2.0f, 2.0f, 1.0f);
            return;
        }
        position += along * ((CLIP_Z - position.z) / along.z);
    }
    if (vinDirection == vec3(0.0f)) {
        vec4 clip = uProjectionMatrix * vec4(position, 1.0f);
        vec2 corner = vec2(vinSide == 1.0f || vinSide == 2.0f ? 1.0f : -1.0f, vinSide >= 2.0f ? 1.0f : -1.0f);
        gl_Position = clip + vec4(corner * uLineWidth * vinWidth / uScreenSize * clip.w, 0.0f, 0.0f);
        return;
    }
    vec4 start = uProjectionMatrix * vec4(position, 1.0f);
    vec4 end = uProjectionMatrix * vec4(position + (along.z > 0.0f ? -along : along), 1.0f);
    vec3 ndc1 = start.xyz / start.w;
    vec3 ndc2 = end.xyz / end.w;
    vec2 screenDir = (ndc2.xy - ndc1.xy) * uScreenSize;
    float len = length(screenDir);
    vec2 direction = len > 0.0f ? screenDir / len : vec2(1.0f, 0.0f);
    vec2 offset = vec2(-direction.y, direction.x) * uLineWidth * vinWidth / uScreenSize;
    if (offset.x < 0.0f) offset = -offset;
    gl_Position = vec4((ndc1 + vec3(offset * vinSide, 0.0f)) * start.w, start.w);
}
