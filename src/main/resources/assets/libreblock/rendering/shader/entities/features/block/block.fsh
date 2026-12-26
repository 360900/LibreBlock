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


#include "libreblock:transparency"


#include "libreblock:tint"
#include "libreblock:texture"
#include "libreblock:alpha"
#include "libreblock:fog"
#include "libreblock:animation"
#include "libreblock:glint"
#include "libreblock:diffuse"

uniform float uAlphaCutout;

#ifdef ITEM_DIFFUSE
uniform bool uDiffuse;
#else
flat in uint finDiffuse;
#endif

void main() {
    applyDefaults();
    vec4 glintColor = finGlint != 0u ? glint_texel(glint_uv()) : vec4(0.0f);
    if ((finGlint & GLINT_OVERLAY) != 0u) {
        glint_pass(glintColor);
        return;
    }
    applyTint();
    vec4 texel = texture_surface(finTextureArray, getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer)));
    #ifdef ALPHA_CUTOUT
    if (texel.a < ALPHA_CUTOUT && (finTextureArray & TEXTURE_UNCUT) == 0u) discard;
    #else
    discard_if_0(texel.a);
    #endif
    if (texel.a < uAlphaCutout && (finTextureArray & TEXTURE_UNCUT) == 0u) discard;
    foutColor *= texel;
    #ifdef ITEM_DIFFUSE
    if (uDiffuse) foutColor.rgb *= diffuse();
    #else
    if (finDiffuse != 0u) foutColor.rgb *= diffuse();
    #endif
    glint_alpha();
    glint_apply(glintColor);
    fog_set();
    transparency_output();
}
