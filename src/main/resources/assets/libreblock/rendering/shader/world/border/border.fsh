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

#define OIT_ADDITIVE
#include "libreblock:transparency"

uniform vec4 uTintColor;
uniform uint uTexture;
uniform vec2 uUVEnd;
uniform vec2 uTextureSize;
uniform int uMaxLevel;

in vec2 finUV;

#include "libreblock:texture"

// rendering/shaders-core 40: the depth bounds and transmittance stages of improved transparency take the texture alpha without the tint
// rendering/textures rule 55: linear minification with linear mipmaps, linear magnification only with blur, repeat or clamp addressing, emulated on the shared texture array

vec2 levelSize(int level) {
    return max(floor(uTextureSize / float(1 << level)), vec2(1.0f));
}

vec4 texel(vec2 position, int level) {
    vec2 size = levelSize(level);
    vec2 wrapped = (uTexture & TEXTURE_CLAMP) != 0u ? clamp(position, vec2(0.0f), size - 1.0f) : mod(position, size);
    vec2 uv = (wrapped + 0.5f) / size * uUVEnd;
    return texture_lod(uTexture >> 27u, vec3(uv, texture_layer(uTexture)), float(level));
}

vec4 bilinear(vec2 uv, int level) {
    vec2 position = uv * levelSize(level) - 0.5f;
    vec2 base = floor(position);
    vec2 f = position - base;
    vec4 bottom = mix(texel(base, level), texel(base + vec2(1.0f, 0.0f), level), f.x);
    vec4 top = mix(texel(base + vec2(0.0f, 1.0f), level), texel(base + vec2(1.0f, 1.0f), level), f.x);
    return mix(bottom, top, f.y);
}

vec4 sampleWall(vec2 uv) {
    vec2 scaled = uv * uTextureSize;
    float lod = log2(max(length(dFdx(scaled)), length(dFdy(scaled))));
    if (!(lod > 0.0f)) return (uTexture & TEXTURE_LINEAR) != 0u ? bilinear(uv, 0) : texel(floor(scaled), 0);
    lod = min(lod, float(uMaxLevel));
    int low = int(floor(lod));
    int high = min(low + 1, uMaxLevel);
    return mix(bilinear(uv, low), bilinear(uv, high), lod - float(low));
}

void main() {
    vec4 color = sampleWall(finUV);
    if (color.a == 0.0f) discard;
    #if defined(OIT_STAGE) && OIT_STAGE < 3
    foutColor = color;
    #else
    foutColor = color * uTintColor;
    #endif
    transparency_output();
}
