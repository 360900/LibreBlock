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

out lowp vec4 foutColor;

uniform uint uTexture;
uniform vec2 uUVEnd;
uniform vec4 uLightColor;
uniform uint uPerFace;

in vec2 finBeamUV;
in lowp vec4 finFront;
in lowp vec4 finBack;

#include "libreblock:texture"
#include "libreblock:fog"

// rendering/shaders-core rule 27: a repeating texture, cutout 0.1, times the lit vertex colour and the lightmap colour
void main() {
    vec4 texel = getTexture(uTexture >> 27u, vec3(fract(finBeamUV) * uUVEnd, texture_layer(uTexture)), 0u);
    if (texel.a < 0.1f) discard;
    foutColor = texel * (uPerFace != 0u && !gl_FrontFacing ? finBack : finFront) * uLightColor;
    fog_set();
}
