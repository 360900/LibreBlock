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

#ifndef INCLUDE_LIBREBLOCK_ANIMATION
#define INCLUDE_LIBREBLOCK_ANIMATION

/*
* Available defines:
* - FIXED_MIPMAP_LEVEL
* - TRANSPARENT
* - FOG
* - ALPHA_CUTOUT
*/

// in/out

#ifdef SHADER_TYPE_VERTEX
uint textureArray;
float textureLayer;

#ifndef HAS_GEOMETRY_SHADER
flat out uint finTextureArray;
flat out float finTextureLayer;
out mediump vec2 finTextureUV;
#endif

#elif defined SHADER_TYPE_GEOMETRY
 flat out uint finTextureArray;
flat out float finTextureLayer;
out mediump vec2 finTextureUV;

#elif defined SHADER_TYPE_FRAGMENT
 flat in uint finTextureArray;
flat in float finTextureLayer;
in mediump vec2 finTextureUV;
#endif



#ifdef SHADER_TYPE_FRAGMENT
#include "libreblock:texture"
#include "libreblock:alpha"


void applyTexel() {
    #ifdef TERRAIN_SAMPLING
vec4 texel = texture_terrain(finTextureArray, vec3(finTextureUV, finTextureLayer), dFdx(finTextureUV), dFdy(finTextureUV));
    #else
vec4 texel = texture_surface(finTextureArray, getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer)));
    #endif
    #ifdef ALPHA_CUTOUT
    if (texel.a < ALPHA_CUTOUT) discard;
    #else
if ((finTextureArray & TEXTURE_CUTOUT) != 0u && texel.a < 0.1f) discard;
discard_if_0(texel.a);
    #endif

foutColor *= texel;

    #if defined(FOG) && !defined(FOG_TERRAIN)
    fog_set();
    #endif
}

#endif

#ifdef SHADER_TYPE_VERTEX

// texture handle and layer of a shader texture id, see texture.glsl
uint animation_extractArray(uint animation) {
    return (animation >> 27u) | (animation & 8391776u) | (animation & 67108864u);
}
uint animation_extractLayer(uint animation) {
    return (animation >> 12u) & 0x7FFu;
}
void setTexture(uint animation) {
textureArray = animation_extractArray(animation);
textureLayer = animation_extractLayer(animation);
}

void setTexture(float animation) {
    setTexture(floatBitsToUint(animation));
}

#ifndef HAS_GEOMETRY_SHADER
void setTexture(vec2 uv, uint animation) {
    setTexture(animation);
    finTextureUV = uv;

    finTextureArray = textureArray;
finTextureLayer = textureLayer;
}

void setTexture(vec2 uv, float animation) {
    setTexture(uv, floatBitsToUint(animation));
}
#endif
#endif

#endif
