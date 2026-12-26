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

#define FOG

in vec3 finFragmentPosition;
#if defined(FOG_HAND) || defined(FOG_TERRAIN)
#define FOG_VERTEX
in float finFogSpherical;
in float finFogCylindrical;
#endif

uniform vec3 uCameraPosition;
uniform float uFogStart = 0.0f;
uniform float uFogEnd = 1024.0f;
uniform float uFogRenderStart = 172.8f;
uniform float uFogRenderEnd = 192.0f;
uniform vec4 uFogColor;
uniform uint uFogFlags = 0u;

#define FOG_ENABLE 0x01u
#define FOG_IMPROVED 0x02u

float fog_ramp(float distance, float start, float end) {
    if (distance <= start) return 0.0f;
    if (distance >= end) return 1.0f;
    return (distance - start) / (end - start);
}

float fog_environmental() {
#ifdef FOG_VERTEX
    return fog_ramp(finFogSpherical, uFogStart, uFogEnd);
#else
    return fog_ramp(length(finFragmentPosition - uCameraPosition), uFogStart, uFogEnd);
#endif
}

float fog_render() {
#ifdef FOG_VERTEX
    return fog_ramp(finFogCylindrical, uFogRenderStart, uFogRenderEnd);
#else
    vec3 delta = finFragmentPosition - uCameraPosition;
    return fog_ramp(max(length(delta.xz), abs(delta.y)), uFogRenderStart, uFogRenderEnd);
#endif
}

float fog_calculate_alpha() {
    return 1.0f - max(fog_environmental(), fog_render());
}

#ifdef FOG_TERRAIN
// The sky target, premultiplied cloud colour and cloud depth at layer zero.
uniform uint uFogSky = 0xFFFFFFFFu;
uniform uint uFogClouds = 0xFFFFFFFFu;
uniform uint uFogCloudDepth = 0xFFFFFFFFu;
#ifdef SINGLE_TEXTURE
uniform sampler2DArray uFogSkyImage;
uniform sampler2DArray uFogCloudImage;
uniform sampler2DArray uFogCloudDepthImage;
#endif

// the background behind a terrain fragment with improved fog: the sky target's pixel, and the clouds with improved transparency
vec3 fog_terrain_background() {
    ivec3 pixel = ivec3(ivec2(gl_FragCoord.xy), 0);
    vec3 background = uFogColor.rgb;
    #ifdef SINGLE_TEXTURE
    if (uFogSky < uint(TEXTURE_UNITS)) background = texelFetch(uFogSkyImage, pixel, 0).rgb;
    if (uFogCloudDepth < uint(TEXTURE_UNITS) && texelFetch(uFogCloudDepthImage, pixel, 0).r > gl_FragCoord.z) return background;
    if (uFogClouds < uint(TEXTURE_UNITS)) {
        vec4 color = texelFetch(uFogCloudImage, pixel, 0);
        background += color.a * (color.rgb / (color.a == 0.0f ? 1.0f : color.a) - background);
    }
    #else
    // Sky, cloud depth, cloud color; share the fetch rather than dispatching through all samplers three times.
    for (int tap = 0; tap < 3; tap++) {
        uint unit = tap == 0 ? uFogSky : (tap == 1 ? uFogCloudDepth : uFogClouds);
        if (unit >= uint(TEXTURE_UNITS)) continue;
        vec4 value = texture_fetch(unit, pixel);
        if (tap == 0) background = value.rgb;
        else if (tap == 1 && value.r > gl_FragCoord.z) break;
        else if (tap == 2) background += value.a * (value.rgb / (value.a == 0.0f ? 1.0f : value.a) - background);
    }
    #endif
    return background;
}

#endif

// mix(foutColor.rgb, target, factor) as x × (1 − a) + y × a in compound assignments: Mesa warns about an output a function reads before any assignment to it
void fog_mix(vec3 target, float factor) {
    foutColor.rgb *= 1.0f - factor;
    foutColor.rgb += target * factor;
}

// one distance for both ramps, such as the eye-space depth 1 / gl_FragCoord.w
void fog_set(float distance) {
    if ((uFogFlags & FOG_ENABLE) == 0u) return;
    float amount = max(fog_ramp(distance, uFogStart, uFogEnd), fog_ramp(distance, uFogRenderStart, uFogRenderEnd));
    fog_mix(uFogColor.rgb, amount * uFogColor.a);
}

#ifdef FOG_TERRAIN
void fog_terrain(float fade) {
    bool fog = (uFogFlags & FOG_ENABLE) != 0u;
    if (!fog && fade >= 1.0f) return;
    bool improved = (uFogFlags & FOG_IMPROVED) != 0u;
    vec3 background = improved ? fog_terrain_background() : uFogColor.rgb;
    if (fog) {
        float environmental = fog_environmental();
        float render = fog_render();
        float amount = max(environmental, render);
        float blend = max(smoothstep(0.9f, 1.0f, environmental), render);
        vec3 target = improved ? mix(uFogColor.rgb, background, blend) : uFogColor.rgb;
        fog_mix(target, amount * uFogColor.a);
    }
    if (fade < 1.0f) foutColor.rgb = mix(background, foutColor.rgb, fade);
}
#else
void fog_set() {
    if ((uFogFlags & FOG_ENABLE) == 0u) return;
    float environmental = fog_environmental();
    float render = fog_render();
    float amount = max(environmental, render);
    fog_mix(uFogColor.rgb, amount * uFogColor.a);
}
#endif
