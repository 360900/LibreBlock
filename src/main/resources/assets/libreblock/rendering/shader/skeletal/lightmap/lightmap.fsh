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

flat in vec4 finLight;
#ifdef INSTANCED
flat in vec4 finOverlay;
#define uOverlay finOverlay
#else
uniform vec4 uOverlay;
#endif
uniform float uAlphaCutout;

flat in uint finDissolveArray;
flat in float finDissolveLayer;
in vec2 finDissolveUV;

// rendering/shaders-core rule 27: texture times lit colour, then the overlay mix of rule 23, then the lightmap, then the inline glint; rule 30 for the separate glint pass
void main() {
    applyDefaults();
    if ((finGlint & GLINT_OVERLAY) != 0u) {
        #ifdef OIT_STAGE
        discard;
        #endif
        glint_pass();
        return;
    }
    vec4 texel = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
    #ifdef OIT_STAGE
    #ifdef OIT_ADDITIVE
    texel.a = min(texel.a, 0.99f);// the energy swirl never culls what is behind it
    #endif
    #endif
    if (texel.a < uAlphaCutout) discard;
    if (finDissolveArray != 0xFFFFFFFFu) {
        if (finFaceTintColor.a < getTexture(finDissolveArray, vec3(finDissolveUV, finDissolveLayer)).a) discard;
        foutColor *= vec4(finFaceTintColor.rgb, 1.0f);
    } else {
        applyTint();
    }
    foutColor *= texel;
    glint_alpha();
    foutColor.rgb = mix(uOverlay.rgb, foutColor.rgb, uOverlay.a);
    foutColor *= finLight;
    glint_apply();
    fog_set();
    transparency_output();
}
