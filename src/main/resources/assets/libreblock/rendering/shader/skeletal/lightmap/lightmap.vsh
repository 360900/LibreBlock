/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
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

layout (location = 0) in vec3 vinPosition;
layout (location = 1) in vec2 vinUV;
layout (location = 2) in float vinTransformNormal; // transform (0x7F000), normal (0xFFF)
layout (location = 3) in float vinTexture;

out vec3 finFragmentPosition;
flat out vec4 finLight;

#include "libreblock:tint"
#include "libreblock:animation"
#include "libreblock:light"
#include "libreblock:skeletal/vertex"
#ifndef NO_GLINT
#include "libreblock:glint"
#endif

#define NO_TEXTURE_OVERRIDE 0xFFFFFFFFu

#ifdef INSTANCED
flat out vec4 finOverlay;
#else
uniform uint uLight;
uniform vec4 uTintColor;
uniform float uTintAlpha;
#endif
#ifndef NO_GLINT
uniform uint uGlint;
#endif
uniform uint uTextureOverride;// a texture drawn in place of the mesh's own (armor trims)
uniform vec2 uTextureScale;
uniform vec2 uTextureOffset;
uniform mat4 uTextureMatrix;// rendering/shaders-core rule 19, applied to the texture coordinate of the render types that scroll it (rule 27)
uniform bool uCardinalLight;// false for the render types without cardinal lighting
uniform bool uPerFaceLight;// false for the default-lit render types, whose back faces are lit by the normal

#ifndef INSTANCED
uniform uint uDissolve;
uniform vec2 uDissolveScale;
flat out uint finDissolveArray;
flat out float finDissolveLayer;
out vec2 finDissolveUV;
#endif


void main() {
    run_skeletal(floatBitsToUint(vinTransformNormal), vinPosition);
    if (!uCardinalLight) {
        finTintColor = vec4(1.0f);
    }
    if (!uCardinalLight || !uPerFaceLight) finBackTintColor = finTintColor;
    uint texture = floatBitsToUint(vinTexture);
    vec2 uv = (uTextureMatrix * vec4(vinUV, 0.0f, 1.0f)).xy;
    if (uTextureOverride == NO_TEXTURE_OVERRIDE) {
        setTexture(uv, texture);
    } else {
        setTexture(uv * uTextureScale + uTextureOffset, uTextureOverride);
    }
    #ifndef NO_GLINT
    glint_set(uGlint, texture, vinUV, vec2(0.0f));
    #endif
    #ifndef INSTANCED
    finDissolveArray = uDissolve == NO_TEXTURE_OVERRIDE ? NO_TEXTURE_OVERRIDE : animation_extractArray(uDissolve);
    finDissolveLayer = float(animation_extractLayer(uDissolve));
    finDissolveUV = vinUV * uDissolveScale;
    #endif

    #ifdef INSTANCED
    mat4 instance = SKELETAL_INSTANCE;
    vec4 tint = instance[0];
    finOverlay = instance[1];
    uint light = uint(instance[2].x);
    #else
    vec4 tint = vec4(uTintColor.rgb, uTintColor.a * uTintAlpha);
    uint light = uLight;
    #endif
    finTintColor *= tint;
    finBackTintColor *= tint;
    finLight = getLight(light & 0xFFu);
}
