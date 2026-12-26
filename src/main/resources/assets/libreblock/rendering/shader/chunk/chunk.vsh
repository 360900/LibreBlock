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

layout (location = 0) in vec3 vinPosition;
layout (location = 1) in float vinAmbientUV; // Block light (0xFF000000); packed uv
layout (location = 2) in float vinTexture;
layout (location = 3) in float vinLightTint; // Sky light (0xFF000000); 3 bytes color (0x00FFFFFF)

out vec3 finFragmentPosition;
out float finFogSpherical;
out float finFogCylindrical;

uniform mat4 uViewProjectionMatrix;
#ifdef SIGN_TEXT_ORIGIN
uniform vec3 uSignOrigin;
#endif

uniform vec3 uCameraPosition;
uniform float uSectionVisibility = 1.0f;
out float finFade;

#include "libreblock:vsh"
#include "libreblock:tint"
#include "libreblock:color"
#include "libreblock:light"
#include "libreblock:animation"

void main() {
    vec3 position = vinPosition;
    #ifdef SIGN_TEXT_ORIGIN
    position += uSignOrigin;
    #endif
    gl_Position = uViewProjectionMatrix * vec4(position, 1.0f);
    uint lightTint = floatBitsToUint(vinLightTint);
    uint ambientUV = floatBitsToUint(vinAmbientUV);
    finTintColor = getRGBColor(lightTint & 0xFFFFFFu) * getLight(float(ambientUV >> 24u), float(lightTint >> 24u));
    finFragmentPosition = position;
    vec3 fogPosition = position - uCameraPosition;
    finFogSpherical = length(fogPosition);
    finFogCylindrical = max(length(fogPosition.xz), abs(fogPosition.y));
    finFade = mix(1.0f, uSectionVisibility, clamp((finFogSpherical - 16.0f) / 16.0f, 0.0f, 1.0f));

    vec2 uv = uv_unpack(ambientUV);

    setTexture(uv, vinTexture);
}
