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

layout (location = 0) in vec3 vinPosition;
layout (location = 1) in vec2 vinUV;
layout (location = 2) in float vinPartTransformNormal; // part(0x1FD0000) transform (0x7F000), normal (0xFFF)

out vec3 finFragmentPosition;


uniform uint uIndexLayer;
uniform uint uCapeLayer;
uniform uint uSkinParts;
uniform uint uWingsGlint;

flat out uint finAllowTransparency;
flat out uint finAlphaCutout;
flat out uint finHurtOverlay;

#include "libreblock:tint"
#include "libreblock:skeletal/vertex"
#include "libreblock:color"
#include "libreblock:animation"
#include "libreblock:glint"

#define POSITIVE_INFINITY 1.0f / 0.0f

void main() {
    uint partTransformNormal = floatBitsToUint(vinPartTransformNormal);
    uint skinPart = (partTransformNormal >> 19u & 0xFFu);
    if (skinPart > 0u && ((1u << (skinPart - 1u)) & uSkinParts) == 0u) {
        gl_Position = vec4(POSITIVE_INFINITY);
        finTintColor.a = 0.0f;
        return;
    }
    finAllowTransparency = (skinPart >= 2u && skinPart <= 7u) ? 1u : 0u;
    finAlphaCutout = (finAllowTransparency != 0u || skinPart == 11u) ? 1u : 0u;
    finHurtOverlay = (skinPart == 1u || skinPart == 11u) ? 0u : 1u;
    run_skeletal(partTransformNormal, vinPosition);

    setTexture(vinUV, (skinPart == 1u || skinPart == 11u) ? uCapeLayer : uIndexLayer); // the cape and the player-textured elytra
    glint_set(skinPart == 11u ? uWingsGlint : 0u, uCapeLayer, vec2(vinUV.x, vinUV.y * 2.0f), vec2(0.0f));// the elytra uv of its 64x32 texture
}
