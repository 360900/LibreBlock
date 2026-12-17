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

#version 330 core

#include "libreblock:clip"

layout (location = 0) in vec2 vinPosition;
layout (location = 1) in vec2 vinUV;
layout (location = 2) in float vinTexture;
layout (location = 3) in float vinTintColor;

// flat colour bit of the texture id (see ShaderTextureIds): the quad takes its colour from the tint and only its alpha from the texture
flat out uint finFlat;


#include "libreblock:vsh"
#include "libreblock:tint"
#include "libreblock:color"
#include "libreblock:animation"
#include "libreblock:glint"

void main() {
    gl_Position = vec4(vinPosition.xy, CLIP_Z, 1.0f);
    finTintColor = getRGBAColor(floatBitsToUint(vinTintColor));

    setTexture(vinUV, vinTexture);
    finFlat = floatBitsToUint(vinTexture) & 512u;
    glint_set(floatBitsToUint(vinTexture), vinUV, vec3(vinUV.x, 1.0f - vinUV.y, 0.0f));
}
