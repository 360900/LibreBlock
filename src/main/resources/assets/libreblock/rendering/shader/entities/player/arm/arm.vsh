/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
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

#define POSITIVE_INFINITY 1.0f / 0.0f

layout (location = 0) in vec3 vinPosition;
layout (location = 1) in vec2 vinUV;
layout (location = 2) in float vinPartTransformNormal; // part(0x1FD0000) transform (0x7F000), normal (0xFFF)

out vec3 finFragmentPosition;
out float finFogSpherical;
out float finFogCylindrical;


uniform uint uTexture;
uniform vec4 uTintColor;
uniform uint uSkinParts;

uniform mat4 uTransform;
// the pose on world axes around the eye: fog position and, as for world entities, the normal lit by the level light directions (rendering/first-person-light 11)
uniform mat4 uFogTransform;

flat out uint finAllowTransparency;
out lowp vec4 finBackTintColor;


#include "libreblock:tint"
#include "libreblock:color"
#include "libreblock:skeletal/shade"
#include "libreblock:animation"


void run_skeletal(uint inTransformNormal, vec3 inPosition) {
    vec4 position = uTransform * vec4(inPosition, 1.0f);
    gl_Position = position;
    vec3 normal = transformNormal(decodeNormal(inTransformNormal & 0xFFFu), uFogTransform);

    finTintColor = vec4(vec3(cardinalLight(normal)), 1.0f);
    finBackTintColor = vec4(vec3(cardinalLight(-normal)), 1.0f);
    vec3 fogPosition = (uFogTransform * vec4(inPosition, 1.0f)).xyz;
    finFragmentPosition = fogPosition;
    finFogSpherical = length(fogPosition);
    finFogCylindrical = max(length(fogPosition.xz), abs(fogPosition.y));
}


void main() {
    uint partTransformNormal = floatBitsToUint(vinPartTransformNormal);
    uint skinPart = (partTransformNormal >> 19u & 0xFFu);
    if (skinPart > 0u && ((1u << (skinPart - 1u)) & uSkinParts) == 0u) {
        gl_Position = vec4(POSITIVE_INFINITY);
        finTintColor.a = 0.0f;
        return;
    }
    finAllowTransparency = (skinPart >= 2u && skinPart <= 7u) ? 1u : 0u;
    run_skeletal(partTransformNormal, vinPosition);
    finTintColor *= uTintColor;
    finBackTintColor *= uTintColor;

    setTexture(vinUV, uTexture);
}
