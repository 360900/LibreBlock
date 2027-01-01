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

#define DISABLE_MIPMAPS

out lowp vec4 foutColor;

flat in uint finFlat;
flat in uint finEndCube;
in vec2 finScreen;

uniform uint uFontArrays;

#include "libreblock:tint"
#include "libreblock:texture"
#include "libreblock:alpha"
#include "libreblock:animation"
#ifndef GUI_BASIC
#include "libreblock:glint"
#include "libreblock:end_portal"
#endif

void main() {
    #ifndef GUI_BASIC
    if (finEndCube != 0u) {
        foutColor = vec4(end_portal(finScreen, finEndCube == 2u ? 16 : 15), 1.0f) * finTintColor;
        return;
    }
    #endif
    applyDefaults();
    applyTint();
    applyTexel();
    bool flatColor = finFlat == 512u;
    if (finFlat == 896u) foutColor.rgb *= finTintColor.a;
    if (((1u << (finTextureArray & TEXTURE_ARRAY_MASK)) & uFontArrays) != 0u && foutColor.a < 0.1f) discard;
    #ifdef GUI_BASIC
    if (flatColor) foutColor.rgb = finTintColor.rgb;
    #else
    if (flatColor) foutColor.rgb = (finGlint & GLINT_OVERLAY) != 0u ? vec3(0.0f) : finTintColor.rgb;// a flat quad with the overlay glint is a separate glint pass
    glint_alpha();
    if ((finGlint & GLINT_SPECIAL) == 0u) glint_apply();// special glint is added by its overlay quad, which carries the uv
    glint_overlay();
    #endif
}
