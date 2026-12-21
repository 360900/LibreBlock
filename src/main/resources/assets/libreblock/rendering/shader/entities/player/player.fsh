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
#define PER_FACE_TINT

#include "libreblock:transparency"


#include "libreblock:tint"
#include "libreblock:texture"
#include "libreblock:alpha"
#include "libreblock:fog"
#include "libreblock:animation"
#include "libreblock:glint"

flat in uint finAllowTransparency;
flat in uint finAlphaCutout;
flat in uint finHurtOverlay;

uniform vec4 uTintColor;
uniform float uTintAlpha;
uniform vec4 uOverlay;

void main() {
    if (finTintColor.a == 0.0f) discard;
    applyDefaults();
    applyTint();
    vec4 texel = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
    if (finAlphaCutout != 0u && texel.a < 0.1f) discard;
    if (finAllowTransparency == 0u) texel.a = 1.0f;

    foutColor *= texel;
    glint_alpha();
    if (finHurtOverlay != 0u) foutColor.rgb = mix(uOverlay.rgb, foutColor.rgb, uOverlay.a);
    foutColor *= uTintColor;
    foutColor.a *= uTintAlpha;
    glint_apply();

    #ifdef FOG
    fog_set();
    #endif
    transparency_output();
}
