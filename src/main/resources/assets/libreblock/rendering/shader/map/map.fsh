/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
#define FOG_HAND

#include "libreblock:transparency"

#include "libreblock:tint"
#include "libreblock:texture"
#include "libreblock:fog"
#include "libreblock:animation"

void main() {
    applyDefaults();
    vec4 texel = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer));
    foutColor = texel * finTintColor;
    if (foutColor.a < 0.1f) {
        discard;
    }
    fog_set();
    transparency_output();
}
