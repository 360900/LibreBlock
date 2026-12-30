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

#include <minecraft:projection.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:sample_lightmap.glsl>
#ifndef NO_CARDINAL_LIGHTING
#include <minecraft:light.glsl>
#endif

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

#ifndef OIT_ALPHA_ONLY
#ifndef NO_OVERLAY
uniform sampler2D Sampler1;
#endif
#ifndef EMISSIVE
uniform sampler2D Sampler2;
#endif
#endif

layout(location = 0) out float sphericalDistance;
layout(location = 1) out float cylindricalDistance;
#ifdef PER_FACE_LIGHTING
layout(location = 2) out vec4 vertexColorBack;
layout(location = 3) out vec4 vertexColorFront;
#else
layout(location = 2) out vec4 vertexColor;
#endif
#ifndef EMISSIVE
layout(location = 4) out vec4 lightColor;
#endif
#ifndef NO_OVERLAY
layout(location = 5) out vec4 overlayColor;
#endif
layout(location = 6) out vec2 texCoord0;
#ifdef GLINT
layout(location = 7) out vec2 glintCoord;
#endif

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    sphericalDistance = fog_spherical_distance(Position);
    cylindricalDistance = fog_cylindrical_distance(Position);
#ifdef NO_CARDINAL_LIGHTING
    vertexColor = Color;
#else
    vec2 light = minecraft_compute_light(Light0_Direction, Light1_Direction, Normal);
#ifdef PER_FACE_LIGHTING
    vertexColorBack = minecraft_mix_light_separate(-light, Color);
    vertexColorFront = minecraft_mix_light_separate(light, Color);
#else
    vertexColor = minecraft_mix_light_separate(light, Color);
#endif
#endif
#ifndef EMISSIVE
#ifdef OIT_ALPHA_ONLY
    lightColor = vec4(1.0);
#else
    lightColor = sample_lightmap(Sampler2, UV2);
#endif
#endif
#ifndef NO_OVERLAY
#ifdef OIT_ALPHA_ONLY
    overlayColor = vec4(1.0);
#else
    overlayColor = texelFetch(Sampler1, UV1, 0);
#endif
#endif
#ifdef APPLY_TEXTURE_MATRIX
    texCoord0 = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
#else
    texCoord0 = UV0;
#endif
#ifdef GLINT
    glintCoord = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
#endif
}
