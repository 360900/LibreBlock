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

out lowp vec4 foutColor;

in vec3 finPosition;
in vec4 finColor;

uniform vec4 uTint;
uniform vec4 uFogColor;
uniform float uSkyEnd;
uniform uint uFlags;

#define FLAG_FOG 0x01u
#define FLAG_DISCARD_CLEAR 0x02u
#define SINGLE_TEXTURE

#include "libreblock:texture"
#include "libreblock:animation"

void main() {
    if ((uFlags & FLAG_DISCARD_CLEAR) != 0u && finColor.a == 0.0f) discard;
    vec4 texel = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
    if (finColor.a * texel.a == 0.0f) discard;
    foutColor = finColor * uTint * texel;
    if ((uFlags & FLAG_FOG) != 0u) {
        float spherical = length(finPosition);
        float cylindrical = max(length(finPosition.xz), abs(finPosition.y));
        float amount = max(uSkyEnd <= 0.0f ? 1.0f : clamp(spherical / uSkyEnd, 0.0f, 1.0f), cylindrical > uSkyEnd ? 1.0f : 0.0f);
        foutColor.rgb = mix(foutColor.rgb, uFogColor.rgb, amount * uFogColor.a);
    }
}
