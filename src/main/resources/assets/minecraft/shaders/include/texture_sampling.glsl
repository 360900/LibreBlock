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

#ifndef MINECRAFT_TEXTURE_SAMPLING_GLSL
#define MINECRAFT_TEXTURE_SAMPLING_GLSL

// sharp texels with edges as wide as a pixel; du and dv are the change of uv per pixel, footprint the size of a pixel in uv
vec4 sampleNearest(sampler2D source, vec2 uv, vec2 texelSize, vec2 du, vec2 dv, vec2 footprint) {
    vec2 texel = uv / texelSize;
    vec2 center = round(texel) - 0.5;
    vec2 offset = clamp((texel - center - 0.5) * texelSize / footprint + 0.5, 0.0, 1.0);
    return textureGrad(source, (center + offset) * texelSize, du, dv);
}

vec4 sampleNearest(sampler2D source, vec2 uv, vec2 texelSize) {
    vec2 du = dFdx(uv);
    vec2 dv = dFdy(uv);
    return sampleNearest(source, uv, texelSize, du, dv, max(sqrt(du * du + dv * dv), vec2(1.0e-9)));
}

// sampleNearest close up, four samples of a turned grid from afar
vec4 sampleRGSS(sampler2D source, vec2 uv, vec2 texelSize) {
    vec2 du = dFdx(uv);
    vec2 dv = dFdy(uv);
    vec2 footprint = max(sqrt(du * du + dv * dv), vec2(1.0e-9));
    vec4 near = sampleNearest(source, uv, texelSize, du, dv, footprint);
    float texel = min(texelSize.x, texelSize.y);
    float far = smoothstep(texel, 2.0 * texel, max(footprint.x, footprint.y));
    if (far <= 0.0) return near;
    float level = max(0.0, log2(sqrt(length(du) * length(dv)) / texel));
    vec4 sum = textureLod(source, uv + vec2(0.125, 0.375) * texelSize, level);
    sum += textureLod(source, uv + vec2(-0.125, -0.375) * texelSize, level);
    sum += textureLod(source, uv + vec2(0.375, -0.125) * texelSize, level);
    sum += textureLod(source, uv + vec2(-0.375, 0.125) * texelSize, level);
    return mix(near, sum * 0.25, far);
}

#endif
