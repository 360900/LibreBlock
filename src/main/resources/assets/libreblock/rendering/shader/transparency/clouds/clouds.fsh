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

// rendering/terrain rule 101, rendering/shaders-core 41: the cloud target as one full-screen layer of the improved transparency pass, at the cloud depth

#define OIT_FRAGMENT_DEPTH gl_FragDepth
#include "libreblock:transparency"
#include "libreblock:texture"

uniform uint uCloudColor;
uniform uint uCloudDepth;

void main() {
    ivec3 pixel = ivec3(ivec2(gl_FragCoord.xy), 0);
    vec4 color = texture_fetch(uCloudColor, pixel);
    if (color.a <= 0.0f) discard;
    gl_FragDepth = texture_fetch(uCloudDepth, pixel).r;
    foutColor = vec4(color.rgb / color.a, color.a);
    transparency_output();
}
