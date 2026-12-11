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

out lowp vec4 foutColor;

#include "libreblock:tint"
#include "libreblock:texture"
#include "libreblock:fog"
#include "libreblock:animation"

void main() {
    foutColor = getTexture(finTextureArray, vec3(finTextureUV, finTextureLayer)) * finTintColor;
    if (foutColor.a < 0.1f) discard;

    if ((uFogFlags & FOG_ENABLE) == 0u) return;
    float alpha = fog_calculate_alpha();
    if ((uFogFlags & FOG_USE_COLOR) != 0u) {
        foutColor.rgb = mix(uFogColor.rgb, foutColor.rgb, alpha);
    } else {
        fog_mix_alpha(alpha);
    }
}
