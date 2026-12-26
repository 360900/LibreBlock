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

#ifndef MINECRAFT_OIT_DEPTH_SAMPLE_GLSL
#define MINECRAFT_OIT_DEPTH_SAMPLE_GLSL

// negated nearest and farthest linear depth of the pixel
layout(input_attachment_index = 0) uniform subpassInput DepthBoundsSampler;

const float OIT_HIGH_PRECISION_DEPTH_THRESHOLD = 10.0;
const int OIT_LOW_PRECISION_DEPTH_BINS = 2;

float normalizeDepth(float depth) {
    vec2 bounds = subpassLoad(DepthBoundsSampler).rg;
    float nearest = -bounds.r;
    float range = max(bounds.g - nearest, 0.0001);
    float distance = clamp(deviceToLinearDepth(depth) - nearest, 0.0, range);
    float preciseFraction = float(OIT_NUMBER_OF_DEPTH_BINS - OIT_LOW_PRECISION_DEPTH_BINS) / float(OIT_NUMBER_OF_DEPTH_BINS);
    if (preciseFraction * range <= OIT_HIGH_PRECISION_DEPTH_THRESHOLD) return distance / range;
    if (distance <= OIT_HIGH_PRECISION_DEPTH_THRESHOLD) return distance / OIT_HIGH_PRECISION_DEPTH_THRESHOLD * preciseFraction;
    return preciseFraction + (distance - OIT_HIGH_PRECISION_DEPTH_THRESHOLD) / (range - OIT_HIGH_PRECISION_DEPTH_THRESHOLD) * (1.0 - preciseFraction);
}

#endif
