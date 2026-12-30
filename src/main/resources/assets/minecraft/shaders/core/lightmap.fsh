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

layout(std140) uniform LightmapInfo {
    float SkyFactor;
    float BlockFactor;
    float NightVisionFactor;
    float DarknessScale;
    float BossOverlayWorldDarkeningFactor;
    float BrightnessFactor;
    vec3 BlockLightTint;
    vec3 SkyLightColor;
    vec3 AmbientColor;
    vec3 NightVisionColor;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

float curve(float level) {
    return level / (4.0 - 3.0 * level);
}

void main() {
    vec2 level = floor(texCoord * 16.0) / 15.0; // block light and sky light
    float pulse = 0.9 * (2.0 * level.x - 1.0) * (2.0 * level.x - 1.0);
    vec3 color = max(AmbientColor, NightVisionColor * NightVisionFactor);
    color += SkyLightColor * (curve(level.y) * SkyFactor);
    color += mix(BlockLightTint, vec3(1.0), pulse) * (curve(level.x) * BlockFactor);
    color = mix(color, color * vec3(0.7, 0.6, 0.6), BossOverlayWorldDarkeningFactor);
    color = clamp(color - DarknessScale, 0.0, 1.0);

    float brightest = max(color.r, max(color.g, color.b));
    if (brightest > 0.0) {
        float inverse = 1.0 - brightest;
        color = mix(color, color * ((1.0 - inverse * inverse * inverse * inverse) / brightest), BrightnessFactor);
    }
    fragColor = vec4(color, 1.0);
}
