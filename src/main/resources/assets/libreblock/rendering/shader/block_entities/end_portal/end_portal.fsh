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

out lowp vec4 foutColor;

uniform uint uSkyTexture;
uniform vec2 uSkyUVEnd;
uniform uint uPortalTexture;
uniform vec2 uPortalUVEnd;
uniform float uTime;
uniform int uLayers;
uniform vec3 uColors[16];

in vec4 finScreen;

#include "libreblock:texture"
#include "libreblock:fog"

vec4 sampleTexture(uint texture, vec2 uvEnd, vec2 uv) {
    return getTexture(texture >> 28u, vec3(fract(uv) * uvEnd, float((texture >> 12u) & 0xFFFFu)), 0u);
}

void main() {
    vec2 screen = finScreen.xy / finScreen.w;
    vec3 color = sampleTexture(uSkyTexture, uSkyUVEnd, screen).rgb * uColors[0];
    for (int layer = 1; layer <= uLayers; layer++) {
        float angle = radians(float((layer * layer * 4321 + layer * 9) * 2 % 360));
        float scale = (4.5f - float(layer) / 4.0f) * 2.0f;
        vec2 uv = scale * vec2(screen.x * cos(angle) - screen.y * sin(angle), screen.x * sin(angle) + screen.y * cos(angle));
        uv += vec2(17.0f / float(layer), (2.0f + float(layer) / 1.5f) * (uTime * 1.5f));
        color += sampleTexture(uPortalTexture, uPortalUVEnd, 0.5f * uv + 0.25f).rgb * uColors[layer - 1];
    }
    foutColor = vec4(color, 1.0f);
    fog_set();
}
