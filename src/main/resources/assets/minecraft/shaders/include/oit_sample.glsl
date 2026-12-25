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

#ifndef MINECRAFT_OIT_SAMPLE_GLSL
#define MINECRAFT_OIT_SAMPLE_GLSL

layout(input_attachment_index = 2) uniform subpassInput Bins0;
layout(input_attachment_index = 3) uniform subpassInput Bins1;

float sampleAbsorbance(float bins[OIT_NUMBER_OF_DEPTH_BINS], float depth, float absorbance) {
    if (bins[OIT_NUMBER_OF_DEPTH_BINS - 1] == 0.0) return 0.0;
    float position = depth * float(OIT_NUMBER_OF_DEPTH_BINS - 1);
    float part = fract(position);
    int index = clamp(int(floor(position)), 0, OIT_NUMBER_OF_DEPTH_BINS - 1);
    float current = bins[index] - absorbance * (1.0 - part);
    float previous = (index >= 1) ? bins[index - 1] : 0.0;
    return previous + ((position >= float(OIT_NUMBER_OF_DEPTH_BINS)) ? 1.0 : part) * (current - previous);
}

float sampleTransmittance(float depth, float transmittance) {
    vec4 near = subpassLoad(Bins0);
    vec4 far = subpassLoad(Bins1);
    float bins[OIT_NUMBER_OF_DEPTH_BINS] = float[OIT_NUMBER_OF_DEPTH_BINS](near.x, near.y, near.z, near.w, far.x, far.y, far.z, far.w);
    return toTransmittance(sampleAbsorbance(bins, depth, toAbsorbance(transmittance)));
}

#ifdef OIT_ACCUMULATE
vec4 sampleColorForAccumulation(vec4 color, float depth) {
#ifdef OIT_ADDITIVE
    float opacity = 0.0;
#else
    float opacity = color.a;
#endif
    return vec4(color.rgb * color.a, opacity) * sampleTransmittance(normalizeDepth(depth), 1.0 - opacity);
}

vec4 sampleColorForAccumulation(vec4 color) {
    return sampleColorForAccumulation(color, gl_FragCoord.z);
}
#endif

#endif
