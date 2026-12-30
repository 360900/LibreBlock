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
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:oit_common.glsl>
#include <minecraft:oit_depth_sample.glsl>
#include <minecraft:oit_sample.glsl>

layout(input_attachment_index = 1) uniform subpassInput AccumulateSampler;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 accumulated = subpassLoad(AccumulateSampler);
    float transmittance = sampleTransmittance(100000.0, 1.0);
    float coverage = 1.0 - (transmittance < OIT_FULLY_OPAQUE_TOTAL_TRANSMITTANCE ? 0.0 : transmittance);
    if (coverage < 0.00001 && accumulated.r + accumulated.g + accumulated.b < 0.00001) discard;
    float scale = accumulated.a > 0.00001 ? coverage / accumulated.a : 1.0;
    fragColor = vec4(accumulated.rgb * scale, coverage);
    gl_FragDepth = subpassLoad(DepthBoundsSampler).b;
}
