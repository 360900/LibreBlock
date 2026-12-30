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

#include <minecraft:terrainglobals.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:texture_sampling.glsl>
#ifdef OIT
#include <minecraft:oit.glsl>
#endif

layout(location = 0) in float sphericalDistance;
layout(location = 1) in float cylindricalDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;
layout(location = 4) in float chunkVisibility;

uniform sampler2D Sampler0;
#ifdef CHECK_WATER_MASK
uniform sampler2D WaterMaskSampler;
#endif
#ifdef IMPROVED_FOG
uniform sampler2D SkySampler;
#endif
#ifdef CLOUDS_IN_FOG
uniform sampler2D CloudsSampler;
uniform sampler2D CloudsDepthSampler;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

vec3 background() {
    vec3 color = FogColor.rgb;
    ivec2 pixel = ivec2(gl_FragCoord.xy);
#ifdef IMPROVED_FOG
    color = texelFetch(SkySampler, pixel, 0).rgb;
#endif
#ifdef CLOUDS_IN_FOG
    if (texelFetch(CloudsDepthSampler, pixel, 0).r <= gl_FragCoord.z) {
        vec4 clouds = texelFetch(CloudsSampler, pixel, 0);
        if (clouds.a > 0.0) color = mix(color, clouds.rgb / clouds.a, clouds.a);
    }
#endif
    return color;
}

void main() {
#ifdef CHECK_WATER_MASK
    if (gl_FragCoord.z <= texelFetch(WaterMaskSampler, ivec2(gl_FragCoord.xy), 0).r) discard;
#endif
    vec2 texelSize = 1.0 / vec2(TextureSize);
    vec4 color = UseRgss == 1 ? sampleRGSS(Sampler0, texCoord0, texelSize) : sampleNearest(Sampler0, texCoord0, texelSize);
    color *= vertexColor;
#ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) discard;
#endif
#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
#else
    float environmental = linear_fog_value(sphericalDistance, FogEnvironmentalStart, FogEnvironmentalEnd);
    float render = linear_fog_value(cylindricalDistance, FogRenderDistanceStart, FogRenderDistanceEnd);
    vec3 behind = background();
    vec3 fog = mix(FogColor.rgb, behind, max(smoothstep(0.9, 1.0, environmental), render));
    color.rgb = mix(behind, mix(color.rgb, fog, max(environmental, render) * FogColor.a), chunkVisibility);
#ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
#endif
    fragColor = color;
#endif
}
