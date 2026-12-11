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
layout (location = 1) in vec3 vinRight;
layout (location = 2) in vec3 vinUp;
layout (location = 3) in float vinMinUV;
layout (location = 4) in float vinMaxUV;
layout (location = 5) in float vinTexture;
layout (location = 6) in float vinTintColor;
layout (location = 7) in float vinLight;


#include "libreblock:vsh"
#include "libreblock:light"


out Vertex
{
    vec3 right;
    vec3 up;
    vec2 minUV;
    vec2 maxUV;
    flat uint array; flat float layer;

    vec4 tintColor;
} ginVertex;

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
    gl_Position = vec4(vinPosition, 1.0f);
    ginVertex.right = vinRight;
    ginVertex.up = vinUp;

    ginVertex.maxUV = uv_unpack(floatBitsToUint(vinMaxUV));
    ginVertex.minUV = uv_unpack(floatBitsToUint(vinMinUV));

    ginVertex.tintColor = getRGBAColor(floatBitsToUint(vinTintColor)) * getPackedLight(floatBitsToUint(vinLight));

    setTexture(vinTexture);
    ginVertex.array = textureArray;
    ginVertex.layer = textureLayer;
}
