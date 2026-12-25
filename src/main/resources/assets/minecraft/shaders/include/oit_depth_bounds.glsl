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

#ifndef MINECRAFT_OIT_DEPTH_BOUNDS_GLSL
#define MINECRAFT_OIT_DEPTH_BOUNDS_GLSL

layout(location = 0) out vec4 fragColor;

void calculateDepthBounds(float depth, float alpha) {
    if (alpha < 0.01) discard;
    float linear = deviceToLinearDepth(depth);
    fragColor = vec4(-linear, linear, depth, (alpha > OIT_FULLY_OPAQUE_ALPHA) ? depth : 0.0);
}

#endif
