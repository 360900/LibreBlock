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

// rendering/terrain rule 100: total transmittance from the last bin, coverage, premultiplied colour over the scene at the nearest depth bound

uniform sampler2D uAccumulation;
uniform sampler2DArray uBins;
uniform sampler2DArray uBounds;

out vec4 foutColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float absorbance = texelFetch(uBins, ivec3(pixel, 1), 0).a;
    float transmittance = (absorbance == 0.0f) ? 1.0f : clamp(exp(-absorbance), 0.0001f, 1.0f);
    float coverage = 1.0f - ((transmittance < 0.02f) ? 0.0f : transmittance);
    vec4 accumulated = texelFetch(uAccumulation, pixel, 0);
    if (coverage < 0.00001f && accumulated.r + accumulated.g + accumulated.b < 0.00001f) discard;
    float scale = (accumulated.a > 0.00001f) ? coverage / accumulated.a : 1.0f;
    foutColor = vec4(accumulated.rgb * scale, coverage);
    gl_FragDepth = texelFetch(uBounds, ivec3(pixel, 0), 0).b;
}
