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

#include "libreblock:transparency"

uniform uint uTexture;
uniform vec2 uUVEnd;

in vec2 finBeamUV;
in lowp vec4 finBeamColor;

#include "libreblock:texture"
#include "libreblock:alpha"
#include "libreblock:fog"

void main() {
    vec2 uv = fract(finBeamUV) * uUVEnd;
    foutColor = getTexture(uTexture >> 27u, vec3(uv, texture_layer(uTexture)), 0u) * finBeamColor;
    discard_alpha();
    fog_set(1.0f / gl_FragCoord.w);
    transparency_output();
}
