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

in vec2 finUV;

uniform uint uTexture;
uniform vec2 uTextureEnd;

#include "libreblock:texture"
#include "libreblock:fog"

void main() {
    vec4 texel = getTexture(uTexture >> 27u, vec3(fract(finUV) * uTextureEnd, texture_layer(uTexture)), 0);
    if (texel.a < 0.1f) discard;
    foutColor = texel;
    fog_set();
    transparency_output();
}
