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

#ifndef INCLUDE_LIBREBLOCK_END_PORTAL
#define INCLUDE_LIBREBLOCK_END_PORTAL

#include "libreblock:texture"

uniform uint uSkyTexture;
uniform vec2 uSkyUVEnd;
uniform uint uPortalTexture;
uniform vec2 uPortalUVEnd;
uniform float uTime;
uniform vec3 uColors[16];

#ifdef SINGLE_TEXTURE
uniform sampler2DArray uPortalSkySampler;
uniform sampler2DArray uPortalSampler;
#define PORTAL_SAMPLE(image, id, uv) texture_layer_lod(image, id, uv)
#else
#define PORTAL_SAMPLE(image, id, uv) texture_lod((id) >> 27u, vec3(uv, texture_layer(id)), 0.0f)
#endif

vec3 end_portal(vec2 screen, int layers) {
    vec3 color = PORTAL_SAMPLE(uPortalSkySampler, uSkyTexture, fract(screen) * uSkyUVEnd).rgb * uColors[0];
    for (int layer = 1; layer <= layers; layer++) {
        float angle = radians(float((layer * layer * 4321 + layer * 9) * 2 % 360));
        float scale = (4.5f - float(layer) / 4.0f) * 2.0f;
        vec2 uv = scale * vec2(screen.x * cos(angle) - screen.y * sin(angle), screen.x * sin(angle) + screen.y * cos(angle));
        uv += vec2(17.0f / float(layer), (2.0f + float(layer) / 1.5f) * (uTime * 1.5f));
        color += PORTAL_SAMPLE(uPortalSampler, uPortalTexture, fract(0.5f * uv + 0.25f) * uPortalUVEnd).rgb * uColors[layer - 1];
    }
    return color;
}

#undef PORTAL_SAMPLE
#endif
