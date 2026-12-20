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
uniform bool uClip;

out vec3 finFragmentPosition;
out vec4 finColor;

#include "libreblock:color"

// view-space clip plane of gizmo lines, mirrored by the tests' LineProjection
#define CLIP_Z -0.05f

void main() {
    finColor = getRGBAColor(floatBitsToUint(vinColor));
    vec3 world = vinPosition;
    vec3 direction = vinDirection;
    // one orientation for both endpoints of a line, whatever order they were added in
    if (direction.x < 0.0f || (direction.x == 0.0f && (direction.y < 0.0f || (direction.y == 0.0f && direction.z < 0.0f)))) direction = -direction;
    vec3 position = (uViewMatrix * vec4(world, 1.0f)).xyz;
    vec3 along = mat3(uViewMatrix) * direction;
    // gizmo endpoints are clipped in unscaled view space, before layering and the shrink, and fog uses the clipped point
    if (uClip && position.z > CLIP_Z) {
        if (along.z == 0.0f) {
            finFragmentPosition = world;
            gl_Position = vec4(2.0f, 2.0f, 2.0f, 1.0f);
            return;
        }
        float t = (CLIP_Z - position.z) / along.z;
        position += along * t;
        world += direction * t;
    }
    finFragmentPosition = world;
    if (uOrthographic) {
        position.z += 1.0f / 512.0f;
    } else {
        position *= LAYERING;
        along *= LAYERING;
    }
    position *= uViewScale;
    along *= uViewScale;
    vec4 start = uProjectionMatrix * vec4(position, 1.0f);
    if (vinDirection == vec3(0.0f)) {
        vec2 corner = vec2(vinSide == 1.0f || vinSide == 2.0f ? 1.0f : -1.0f, vinSide >= 2.0f ? 1.0f : -1.0f);
        gl_Position = start + vec4(corner * uLineWidth * vinWidth / uScreenSize * start.w, 0.0f, 0.0f);
        return;
    }
    // the screen direction of the line as a homogeneous difference: the same at every point of the line, finite at and across w = 0
    vec4 delta = uProjectionMatrix * vec4(along, 0.0f);
    vec2 screenDir = (delta.xy * start.w - start.xy * delta.w) * uScreenSize;
    float len = length(screenDir);
    vec2 normal = len > 0.0f ? screenDir / len : vec2(1.0f, 0.0f);
    vec2 offset = vec2(-normal.y, normal.x) * uLineWidth * vinWidth / uScreenSize;
    gl_Position = vec4(start.xy + offset * vinSide * start.w, start.zw);
}
