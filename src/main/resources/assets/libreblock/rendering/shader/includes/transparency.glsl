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

// rendering/terrain rules 94 to 100: the geometry stages of the improved transparency pass, OIT_STAGE 1 depth bounds, 2 transmittance, 3 accumulate (TransparencyTargets, ImprovedTransparency)

// (P[3][2], P[2][2], 1 for depth range -1..1 else 0)
uniform vec3 uOitDepth;
// units of uTextures: culled depth bounds (layer 0) and the eight transmittance bins (layers 0 and 1)
uniform uint uOitBounds;
uniform uint uOitBins;

#if OIT_STAGE == 2
layout(location = 0) out vec4 foutBins0;
layout(location = 1) out vec4 foutBins1;
#else
layout(location = 0) out vec4 foutTransparency;
#endif

float transparency_linear(float depth) {
    float d = (uOitDepth.z > 0.5f) ? (depth - 0.5f) * 2.0f : depth;
    return uOitDepth.x / (d + uOitDepth.y);
}

#if OIT_STAGE > 1
float transparency_normalized(float z) {
    vec4 bounds = texture_fetch(uOitBounds, ivec3(gl_FragCoord.xy, 0));
    float nearest = -bounds.r;
    float range = max(bounds.g - nearest, 0.0001f);
    float w = clamp(z - nearest, 0.0f, range);
    if (0.75f * range <= 10.0f) return w / range;
    if (w <= 10.0f) return w / 10.0f * 0.75f;
    return 0.75f + (w - 10.0f) / (range - 10.0f) * 0.25f;
}

float transparency_absorbance(float alpha) {
    return clamp(-log(max(1.0f - alpha, 0.0001f)), 0.0f, 4.0f);
}
#endif

#if OIT_STAGE == 3
float transparency_bin(int index) {
    vec4 bins = texture_fetch(uOitBins, ivec3(ivec2(gl_FragCoord.xy), index >> 2));
    return bins[index & 3];
}
#endif

void transparency_output(vec4 color) {
    float depth = gl_FragCoord.z;
    float z = transparency_linear(depth);
    #if OIT_STAGE == 1
    if (color.a < 0.01f) discard;
    foutTransparency = vec4(-z, z, depth, (color.a > 0.99f) ? depth : 0.0f);
    #else
    float b = transparency_normalized(z) * 7.0f;
    float own = transparency_absorbance(color.a);
    #if OIT_STAGE == 2
    int index = int(floor(b));
    float bins[8];
    for (int k = 0; k < 8; k++) bins[k] = (k > index) ? own : ((k == index) ? own * (1.0f - fract(b)) : 0.0f);
    foutBins0 = vec4(bins[0], bins[1], bins[2], bins[3]);
    foutBins1 = vec4(bins[4], bins[5], bins[6], bins[7]);
    #else
    float front = 0.0f;
    if (transparency_bin(7) != 0.0f) {
        int index = clamp(int(floor(b)), 0, 7);
        float current = transparency_bin(index) - own * (1.0f - fract(b));
        float previous = (index >= 1) ? transparency_bin(index - 1) : 0.0f;
        front = previous + ((b >= 8.0f) ? 1.0f : fract(b)) * (current - previous);
    }
    float transmittance = clamp(exp(-front), 0.0001f, 1.0f);
    foutTransparency = vec4(color.rgb * color.a, color.a) * transmittance;
    #endif
    #endif
}
