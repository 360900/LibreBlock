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

#ifndef MINECRAFT_OIT_GLSL
#define MINECRAFT_OIT_GLSL

#ifdef OIT
#include <minecraft:oit_common.glsl>
#ifdef OIT_DEPTH_BOUNDS
#include <minecraft:oit_depth_bounds.glsl>
#endif
#ifdef OIT_TRANSMITTANCE
#include <minecraft:oit_depth_sample.glsl>
#include <minecraft:oit_add_transmittance.glsl>
#endif
#ifdef OIT_ACCUMULATE
#include <minecraft:oit_depth_sample.glsl>
#include <minecraft:oit_sample.glsl>
#endif
#endif

// what a fragment writes in the stages that only read its alpha
void executeAlphaOnlyPhase(float depth, float alpha) {
#ifdef OIT_DEPTH_BOUNDS
    calculateDepthBounds(depth, alpha);
#endif
#ifdef OIT_TRANSMITTANCE
#ifdef OIT_ADDITIVE
    discard;
#endif
    addTransmittance(1.0 - alpha, depth);
#endif
}

#endif
