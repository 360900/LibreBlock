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

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:fog.glsl>
#ifdef GLINT
#include <minecraft:globals.glsl>
#endif
#ifdef OIT
#include <minecraft:oit.glsl>
#endif

layout(location = 0) in float sphericalDistance;
layout(location = 1) in float cylindricalDistance;
#ifdef PER_FACE_LIGHTING
layout(location = 2) in vec4 vertexColorBack;
layout(location = 3) in vec4 vertexColorFront;
#else
layout(location = 2) in vec4 vertexColor;
#endif
#ifndef EMISSIVE
layout(location = 4) in vec4 lightColor;
#endif
#ifndef NO_OVERLAY
layout(location = 5) in vec4 overlayColor;
#endif
layout(location = 6) in vec2 texCoord0;
#ifdef GLINT
layout(location = 7) in vec2 glintCoord;
#endif

uniform sampler2D Sampler0;
#ifdef GLINT
uniform sampler2D GlintSampler;
#endif
#ifdef DISSOLVE
uniform sampler2D DissolveMaskSampler;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

void main() {
    vec4 color = texture(Sampler0, texCoord0);
#ifdef OIT_ADDITIVE
    color.a = min(color.a, 0.99); // never hides what is behind it
#endif
#ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) discard;
#endif
#ifdef PER_FACE_LIGHTING
    vec4 tint = gl_FrontFacing ? vertexColorFront : vertexColorBack;
#else
    vec4 tint = vertexColor;
#endif
#ifdef DISSOLVE
    if (tint.a < texture(DissolveMaskSampler, texCoord0).a) discard;
    tint.a = 1.0;
#endif
    color *= tint * ColorModulator;
#ifdef GLINT
    color.a = max(color.a, GlintAlpha);
#endif
#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
#else
#ifndef NO_OVERLAY
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
#endif
#ifndef EMISSIVE
    color *= lightColor;
#endif
#ifdef GLINT
    vec3 glint = GlintAlpha * texture(GlintSampler, glintCoord).rgb;
    color.rgb += glint * glint;
#endif
    color = apply_fog(color, sphericalDistance, cylindricalDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
#ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
#endif
    fragColor = color;
#endif
}
