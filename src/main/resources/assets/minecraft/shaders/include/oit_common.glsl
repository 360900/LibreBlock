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

#ifndef MINECRAFT_OIT_COMMON_GLSL
#define MINECRAFT_OIT_COMMON_GLSL

#include <minecraft:projection.glsl>

const float OIT_FULLY_OPAQUE_ALPHA = 0.99;
const float OIT_FULLY_OPAQUE_TOTAL_TRANSMITTANCE = 0.02;

float deviceToLinearDepth(float depth) {
#ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    depth = (depth - 0.5) * 2.0;
#endif
    return ProjMat[3][2] / (depth + ProjMat[2][2]);
}

float toAbsorbance(float transmittance) {
    return clamp(-log(max(transmittance, 0.0001)), 0.0, 4.0);
}

float toTransmittance(float absorbance) {
    return clamp(exp(-absorbance), 0.0001, 1.0);
}

#endif
