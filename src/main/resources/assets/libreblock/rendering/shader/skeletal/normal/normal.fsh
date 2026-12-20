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

#ifdef WATER_MASK
out float foutDepth;
void main() { foutDepth = gl_FragCoord.z; }
#else

#define FOG
#define PER_FACE_TINT
#ifndef ALPHA_CUTOUT
#define ALPHA_CUTOUT 0.1f
#endif

#include "libreblock:transparency"


#include "libreblock:tint"
#include "libreblock:texture"
#include "libreblock:alpha"
#include "libreblock:fog"
#include "libreblock:animation"

uniform vec4 uTintColor;
uniform vec4 uOverlay;

void main() {
    applyDefaults();
    applyTint();
    vec4 texel = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
    if (texel.a < ALPHA_CUTOUT) discard;
    foutColor *= texel;
    foutColor.rgb = mix(uOverlay.rgb, foutColor.rgb, uOverlay.a);
    foutColor *= uTintColor;
    fog_set();
    transparency_output();
}

#endif
