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

uniform float uAlphaCutout;

#ifdef ITEM_DIFFUSE
uniform vec3 uLight0Direction;
uniform vec3 uLight1Direction;
uniform bool uDiffuse;

// the face normal from the winding of the quad, which item meshes emit in emission order
float item_diffuse() {
    vec3 normal = normalize(cross(dFdx(finFragmentPosition), dFdy(finFragmentPosition)));
    if (!gl_FrontFacing) normal = -normal;
    return min(1.0f, (max(0.0f, dot(uLight0Direction, normal)) + max(0.0f, dot(uLight1Direction, normal))) * 0.6f + 0.4f);
}
#endif

void main() {
    applyDefaults();
    if ((finGlint & GLINT_OVERLAY) != 0u) {
        glint_pass();
        return;
    }
    applyTint();
    vec4 texel = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
    #ifdef ALPHA_CUTOUT
    if (texel.a < ALPHA_CUTOUT) discard;
    #else
    discard_if_0(texel.a);
    #endif
    if (texel.a < uAlphaCutout) discard;
    foutColor *= texel;
    #ifdef ITEM_DIFFUSE
    if (uDiffuse) foutColor.rgb *= item_diffuse();
    #endif
    glint_alpha();
    glint_apply();
    fog_set();
    transparency_output();
}
