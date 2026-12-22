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

#version 330 core

layout (location = 0) in vec3 vinPosition;
layout (location = 1) in float vinUV;
layout (location = 2) in float vinTexture;
layout (location = 3) in float vinTint;
layout (location = 4) in float vinLight;

uniform mat4 uViewProjectionMatrix;

out vec3 finFragmentPosition;

#include "libreblock:vsh"
#include "libreblock:tint"
#include "libreblock:light"
#include "libreblock:color"
#include "libreblock:animation"

float lightCoordinate(uint value) {
    return clamp(float(value) / 255.0f + 1.0f / 32.0f, 1.0f / 32.0f, 31.0f / 32.0f) * 16.0f - 0.5f;
}

vec4 lightmapTexel(int block, int sky) {
    return uLightMap[(clamp(sky, 0, 15) << 4) | clamp(block, 0, 15)];
}

vec4 getPackedLight(uint light) {
    float block = lightCoordinate(light & 0xFFFFu);
    float sky = lightCoordinate((light >> 16u) & 0xFFFFu);
    int block0 = int(floor(block));
    int sky0 = int(floor(sky));
    float blockF = block - float(block0);
    float skyF = sky - float(sky0);
    vec4 low = mix(lightmapTexel(block0, sky0), lightmapTexel(block0 + 1, sky0), blockF);
    vec4 high = mix(lightmapTexel(block0, sky0 + 1), lightmapTexel(block0 + 1, sky0 + 1), blockF);
    return vec4(mix(low, high, skyF).rgb, 1.0f);
}

void main() {
    gl_Position = uViewProjectionMatrix * vec4(vinPosition, 1.0f);
    finFragmentPosition = vinPosition;
    finTintColor = getRGBAColor(floatBitsToUint(vinTint)) * getPackedLight(floatBitsToUint(vinLight));
    setTexture(uv_unpack(floatBitsToUint(vinUV)), vinTexture);
}
