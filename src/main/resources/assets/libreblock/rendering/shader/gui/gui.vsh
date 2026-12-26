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
// end cube effect of the texture id (see ShaderTextureIds): 1 end portal, 2 end gateway
flat out uint finEndCube;
out vec2 finScreen;


#include "libreblock:vsh"
#include "libreblock:tint"
#include "libreblock:color"
#include "libreblock:animation"
#ifndef GUI_BASIC
#include "libreblock:glint"
#endif

void main() {
    gl_Position = vec4(vinPosition.xy, CLIP_Z, 1.0f);
    uint texture = floatBitsToUint(vinTexture);
    uint rawTint = floatBitsToUint(vinTintColor);
    finTintColor = getRGBAColor(rawTint);
    setTexture(vinUV, vinTexture);
    finFlat = texture & 512u;
    #ifndef GUI_BASIC
    if ((texture & GLINT_OVERLAY) != 0u) finTintColor = vec4(1.0f);
    int specialU = int(rawTint & 0xFFFFu);
    int specialV = int((rawTint >> 16u) & 0xFFFFu);
    if (specialU >= 32768) specialU -= 65536;
    if (specialV >= 32768) specialV -= 65536;
    vec2 specialUV = (texture & GLINT_SPECIAL) != 0u ? vec2(float(specialU), float(specialV)) / 65536.0f : vec2(0.0f);

    finEndCube = (texture >> 24u) & 3u;
    finScreen = 0.5f * vinPosition + 0.5f;
    glint_set(texture, vinUV, specialUV);
    #endif
}
