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

#ifndef MINECRAFT_FOG_GLSL
#define MINECRAFT_FOG_GLSL

layout(std140) uniform Fog {
    vec4 FogColor;
    float FogEnvironmentalStart;
    float FogEnvironmentalEnd;
    float FogRenderDistanceStart;
    float FogRenderDistanceEnd;
    float FogSkyEnd;
    float FogCloudsEnd;
};

float fog_spherical_distance(vec3 position) {
    return length(position);
}

float fog_cylindrical_distance(vec3 position) {
    return max(length(position.xz), abs(position.y));
}

float linear_fog_value(float distance, float start, float end) {
    if (distance <= start) return 0.0;
    if (distance >= end) return 1.0;
    return (distance - start) / (end - start);
}

float total_fog_value(float spherical, float cylindrical, float environmentalStart, float environmentalEnd, float renderStart, float renderEnd) {
    return max(linear_fog_value(spherical, environmentalStart, environmentalEnd), linear_fog_value(cylindrical, renderStart, renderEnd));
}

vec4 apply_fog(vec4 color, float spherical, float cylindrical, float environmentalStart, float environmentalEnd, float renderStart, float renderEnd, vec4 fogColor) {
    float amount = total_fog_value(spherical, cylindrical, environmentalStart, environmentalEnd, renderStart, renderEnd);
    return vec4(mix(color.rgb, fogColor.rgb, amount * fogColor.a), color.a);
}

#endif
