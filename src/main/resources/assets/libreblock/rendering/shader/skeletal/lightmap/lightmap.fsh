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
#ifndef NO_GLINT
#include "libreblock:glint"
#endif

flat in vec4 finLight;
#ifdef INSTANCED
flat in vec4 finOverlay;
#define uOverlay finOverlay
#else
uniform vec4 uOverlay;
#endif
uniform float uAlphaCutout;

#ifndef INSTANCED
flat in uint finDissolveArray;
flat in float finDissolveLayer;
in vec2 finDissolveUV;
#endif

// rendering/shaders-core rule 27: texture times lit colour, then the overlay mix of rule 23, then the lightmap, then the inline glint; rule 30 for the separate glint pass
void main() {
    applyDefaults();
    #ifndef NO_GLINT
    bool separateGlint = (finGlint & GLINT_OVERLAY) != 0u;
    #ifdef OIT_STAGE
    if (separateGlint) discard;
    #endif
    vec4 glintColor = finGlint != 0u ? glint_texel(glint_uv()) : vec4(0.0f);
    if (separateGlint) {
        glint_pass(glintColor);
        return;
    }
    #endif
    vec4 texel = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
    #ifdef OIT_STAGE
    #ifdef OIT_ADDITIVE
    texel.a = min(texel.a, 0.99f);// the energy swirl never culls what is behind it
    #endif
    #endif
    if (texel.a < uAlphaCutout) discard;
    #ifndef INSTANCED
    if (finDissolveArray != 0xFFFFFFFFu) {
        if (finFaceTintColor.a < getTexture(finDissolveArray, vec3(finDissolveUV, finDissolveLayer)).a) discard;
        foutColor *= vec4(finFaceTintColor.rgb, 1.0f);
    } else
    #endif
    {
        applyTint();
    }
    foutColor *= texel;
    #ifndef NO_GLINT
    glint_alpha();
    #endif
    foutColor.rgb = mix(uOverlay.rgb, foutColor.rgb, uOverlay.a);
    foutColor *= finLight;
    #ifndef NO_GLINT
    glint_apply(glintColor);
    #endif
    fog_set();
    transparency_output();
}
