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

#ifndef MINECRAFT_OIT_ADD_TRANSMITTANCE_GLSL
#define MINECRAFT_OIT_ADD_TRANSMITTANCE_GLSL

layout(location = 0) out vec4 bins[OIT_TRANSMITTANCE_TARGET_COUNT];

void addTransmittance(float transmittance, float depth) {
    float position = normalizeDepth(depth) * float(OIT_NUMBER_OF_DEPTH_BINS - 1);
    float absorbance = toAbsorbance(transmittance);
    int index = int(floor(position));
    float values[OIT_NUMBER_OF_DEPTH_BINS];
    for (int bin = 0; bin < OIT_NUMBER_OF_DEPTH_BINS; bin++) values[bin] = (bin > index) ? absorbance : ((bin == index) ? absorbance * (1.0 - fract(position)) : 0.0);
    bins[0] = vec4(values[0], values[1], values[2], values[3]);
    bins[1] = vec4(values[4], values[5], values[6], values[7]);
}

#endif
