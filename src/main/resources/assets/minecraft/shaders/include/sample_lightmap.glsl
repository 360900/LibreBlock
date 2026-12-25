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

#ifndef MINECRAFT_SAMPLE_LIGHTMAP_GLSL
#define MINECRAFT_SAMPLE_LIGHTMAP_GLSL

// light: block light and sky light, 0 to 1
vec4 sample_lightmap(sampler2D lightmap, vec2 light) {
    return texture(lightmap, clamp(light + 1.0 / 32.0, vec2(1.0 / 32.0), vec2(31.0 / 32.0)));
}

// light: 16 times the block light and 16 times the sky light
vec4 sample_lightmap(sampler2D lightmap, ivec2 light) {
    return sample_lightmap(lightmap, vec2(light) / 255.0);
}

#endif
