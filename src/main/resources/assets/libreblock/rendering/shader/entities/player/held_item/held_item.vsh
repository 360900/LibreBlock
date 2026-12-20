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
layout (location = 1) in float vinUV;
layout (location = 2) in float vinTexture;
layout (location = 3) in float vinTint;// light emission (0xF000000), colour (0xFFFFFF)
layout (location = 4) in vec2 vinGlintUV;
layout (location = 5) in float vinAlpha;

uniform mat4 uViewProjectionMatrix;
uniform mat4 uMatrix;
uniform uint uLight;

out vec3 finFragmentPosition;
out float finFogSpherical;
out float finFogCylindrical;


#include "libreblock:vsh"
#include "libreblock:tint"
#include "libreblock:animation"
#include "libreblock:color"
#include "libreblock:glint"
#include "libreblock:light"

void main() {
    vec4 position = uMatrix * vec4(vinPosition, 1.0f);
    gl_Position = uViewProjectionMatrix * position;
    uint tint = floatBitsToUint(vinTint);
    uint texture = floatBitsToUint(vinTexture);
    uint emission = (tint >> 24u) & 0xFu;
    uint block = max(uLight & 0xFu, emission);
    uint sky = max((uLight >> 4u) & 0xFu, emission);
    finTintColor = (texture & GLINT_OVERLAY) != 0u ? vec4(1.0f) : getRGBColor(tint) * getLight((sky << 4u) | block) * vec4(vec3(1.0f), vinAlpha);
    vec3 fogPosition = position.xyz;
    finFragmentPosition = fogPosition;
    finFogSpherical = length(fogPosition);
    finFogCylindrical = max(length(fogPosition.xz), abs(fogPosition.y));

    vec2 uv = uv_unpack(floatBitsToUint(vinUV));
    setTexture(uv, vinTexture);
    glint_set(texture, uv, vinGlintUV);
}
