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

layout(input_attachment_index = 0) uniform subpassInput DepthBoundsSampler;

layout(location = 0) out vec4 fragColor;

// nothing behind the nearest opaque fragment counts
void main() {
    vec4 bounds = subpassLoad(DepthBoundsSampler);
    fragColor = vec4(bounds.r, min(bounds.g, deviceToLinearDepth(bounds.a)), bounds.ba);
    gl_FragDepth = bounds.a;
}
