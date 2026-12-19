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
// units of uTextures holding the sky target, the cloud target's premultiplied colour and its depth (layer 0), or none
uniform uint uFogSky = 0xFFFFFFFFu;
uniform uint uFogClouds = 0xFFFFFFFFu;
uniform uint uFogCloudDepth = 0xFFFFFFFFu;

// the cloud target laid over the sky pixel where the stored cloud depth is at or behind the fragment
vec3 fog_clouds(vec3 sky) {
    if (uFogClouds >= uint(TEXTURE_UNITS)) return sky;
    ivec3 pixel = ivec3(ivec2(gl_FragCoord.xy), 0);
    if (texture_fetch(uFogCloudDepth, pixel).r > gl_FragCoord.z) return sky;
    vec4 cloud = texture_fetch(uFogClouds, pixel);
    return sky + cloud.a * (cloud.rgb / ((cloud.a == 0.0f) ? 1.0f : cloud.a) - sky);
}

// the background behind a terrain fragment with improved fog: the sky target's pixel, and the clouds with improved transparency
vec3 fog_terrain_background() {
    if (uFogSky >= uint(TEXTURE_UNITS)) return fog_clouds(uFogColor.rgb);
    return fog_clouds(texture_fetch(uFogSky, ivec3(ivec2(gl_FragCoord.xy), 0)).rgb);
}

// what a fading terrain fragment blends towards: the background with improved fog, else the fog color
vec3 fog_fade_background() {
    if ((uFogFlags & FOG_IMPROVED) == 0u) return uFogColor.rgb;
    return fog_terrain_background();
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

void fog_set() {
    if ((uFogFlags & FOG_ENABLE) == 0u) return;
    float environmental = fog_environmental();
    float render = fog_render();
    float amount = max(environmental, render);
    vec3 target = uFogColor.rgb;
    #ifdef FOG_TERRAIN
    if ((uFogFlags & FOG_IMPROVED) != 0u) {
        float background = max(smoothstep(0.9f, 1.0f, environmental), render);
        target = mix(uFogColor.rgb, fog_terrain_background(), background);
    }
    #endif
    fog_mix(target, amount * uFogColor.a);
}
