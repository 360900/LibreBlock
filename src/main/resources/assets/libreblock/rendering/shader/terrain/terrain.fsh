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

#define FOG
#define FOG_TERRAIN

#include "libreblock:transparency"

in float finFade;

#ifdef WATER_MASK
uniform uint uWaterMask = 0xFFFFFFFFu;
#endif


#include "libreblock:tint"
#include "libreblock:texture"
#include "libreblock:alpha"
#include "libreblock:fog"
#include "libreblock:animation"

void main() {
    applyDefaults();
    applyTint();
    applyTexel();
    #ifdef ALPHA_CUTOFF
    if (foutColor.a < ALPHA_CUTOFF) discard;
    #endif
    #ifdef WATER_MASK
    if (uWaterMask < uint(TEXTURE_UNITS)) {
        float mask = texture_fetch(uWaterMask, ivec3(ivec2(gl_FragCoord.xy), 0)).r;
        if (gl_FragCoord.z <= mask) discard;
    }
    #endif
    #ifdef OPAQUE_LAYER
    foutColor.a = 1.0f;
    #endif
    if (finFade < 1.0f) foutColor.rgb = mix(fog_fade_background(), foutColor.rgb, finFade);
    transparency_output();
}
