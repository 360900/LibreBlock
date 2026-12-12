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

#define FOG
#ifndef ALPHA_CUTOUT
#define ALPHA_CUTOUT 0.1f
#endif

out lowp vec4 foutColor;

#include "libreblock:tint"
#include "libreblock:texture"
#include "libreblock:alpha"
#include "libreblock:fog"
#include "libreblock:animation"

flat in vec4 finLight;
uniform vec4 uOverlay;

// rendering/shaders-core rule 27: texture times lit colour, then the overlay mix of rule 23, then the lightmap
void main() {
    applyDefaults();
    applyTint();
    vec4 texel = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
    if (texel.a < ALPHA_CUTOUT) discard;
    foutColor *= texel;
    foutColor.rgb = mix(uOverlay.rgb, foutColor.rgb, uOverlay.a);
    foutColor *= finLight;
    fog_set();
}
