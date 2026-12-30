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

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:matrix.glsl>

layout(location = 0) in vec4 screenPosition;
layout(location = 1) in float sphericalDistance;
layout(location = 2) in float cylindricalDistance;

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

layout(location = 0) out vec4 fragColor;

const vec3 LAYERS[16] = vec3[16](
    vec3(0.022087, 0.098399, 0.110818),
    vec3(0.011892, 0.095924, 0.089485),
    vec3(0.027636, 0.101689, 0.100326),
    vec3(0.046564, 0.109883, 0.114838),
    vec3(0.064901, 0.117696, 0.097189),
    vec3(0.063761, 0.086895, 0.123646),
    vec3(0.084817, 0.111994, 0.166380),
    vec3(0.097489, 0.154120, 0.091064),
    vec3(0.106152, 0.131144, 0.195191),
    vec3(0.097721, 0.110188, 0.187229),
    vec3(0.133516, 0.138278, 0.148582),
    vec3(0.070006, 0.243332, 0.235792),
    vec3(0.196766, 0.142899, 0.214696),
    vec3(0.047281, 0.315338, 0.321970),
    vec3(0.204675, 0.390010, 0.302066),
    vec3(0.080955, 0.314821, 0.661491)
);

vec3 portal(float layer, vec2 uv) {
    float angle = radians((layer * layer * 4321.0 + layer * 9.0) * 2.0);
    vec2 place = mat2_rotate_z(angle) * uv * ((4.5 - layer / 4.0) * 2.0);
    place += vec2(17.0 / layer, (2.0 + layer / 1.5) * (GameTime * 1.5));
    return texture(Sampler1, 0.5 * place + 0.25).rgb;
}

void main() {
    vec2 uv = screenPosition.xy / screenPosition.w;
    vec3 color = texture(Sampler0, uv).rgb * LAYERS[0];
    for (int layer = 1; layer <= PORTAL_LAYERS; layer++) color += portal(float(layer), uv) * LAYERS[layer - 1];
    fragColor = apply_fog(vec4(color, 1.0), sphericalDistance, cylindricalDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
