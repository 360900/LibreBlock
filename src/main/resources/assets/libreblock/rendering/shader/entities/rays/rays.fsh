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

#define OIT_ADDITIVE
#include "libreblock:transparency"

in lowp vec4 finRayColor;

uniform vec4 uColorModulator;

#include "libreblock:fog"

// rendering/shaders-core rule 35: the vertex colour, alpha included, faded by 1 minus the fog amount
void main() {
    float amount = (uFogFlags & FOG_ENABLE) == 0u ? 0.0f : max(fog_environmental(), fog_render()) * uFogColor.a;
    foutColor = finRayColor * uColorModulator * (1.0f - amount);
    transparency_output();
}
