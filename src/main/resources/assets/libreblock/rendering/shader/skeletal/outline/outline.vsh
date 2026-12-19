/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
layout (location = 2) in float vinTransformNormal; // transform (0x7F000), normal (0xFFF)
layout (location = 3) in float vinTexture;

out vec3 finFragmentPosition;

#include "libreblock:tint"
#include "libreblock:animation"
#include "libreblock:skeletal/vertex"

#define NO_TEXTURE_OVERRIDE 0xFFFFFFFFu

uniform uint uTextureOverride;// the texture the draw replaced the mesh's own with (armor trims)
uniform vec2 uTextureScale;
uniform vec2 uTextureOffset;


void main() {
    run_skeletal(floatBitsToUint(vinTransformNormal), vinPosition);
    if (uTextureOverride == NO_TEXTURE_OVERRIDE) {
        setTexture(vinUV, vinTexture);
    } else {
        setTexture(vinUV * uTextureScale + uTextureOffset, uTextureOverride);
    }
}
