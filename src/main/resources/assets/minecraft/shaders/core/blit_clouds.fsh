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

#ifdef OIT
#include <minecraft:oit.glsl>
#endif

uniform sampler2D InSampler;
uniform sampler2D InDepthSampler;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 color = texelFetch(InSampler, pixel, 0);
    if (color.a <= 0.0) discard;
    color.rgb /= color.a;
    float depth = texelFetch(InDepthSampler, pixel, 0).r;
    gl_FragDepth = depth;
#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(depth, color.a);
#else
#ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color, depth);
#endif
    fragColor = color;
#endif
}
