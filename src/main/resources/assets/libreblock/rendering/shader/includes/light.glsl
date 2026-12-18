/*
 * LibreBlock
 * Copyright (C) 2020 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

layout(std140) uniform uLightMapBuffer
{
    vec4 uLightMap[16 * 16];// ToDo: uint[256] should work without padding, but it seems there is padding. Using vec4 for now.
};


// block and sky in 0..240 (level * 16), filtered linearly between levels
lowp vec4 getLight(float block, float sky) {
    vec2 level = clamp(vec2(block, sky) * (16.0f / 255.0f), 0.0f, 15.0f);
    uvec2 low = uvec2(floor(level));
    uvec2 high = min(low + 1u, uvec2(15u));
    vec2 fraction = level - vec2(low);
    vec4 bottom = mix(uLightMap[(low.y << 4u) | low.x], uLightMap[(low.y << 4u) | high.x], fraction.x);
    vec4 top = mix(uLightMap[(high.y << 4u) | low.x], uLightMap[(high.y << 4u) | high.x], fraction.x);
    return mix(bottom, top, fraction.y);
}

// packed block and sky light levels (each 4 bits)
lowp vec4 getLight(uint light) {
    return getLight(float((light & 0xFu) * 16u), float(((light >> 4u) & 0xFu) * 16u));
}
