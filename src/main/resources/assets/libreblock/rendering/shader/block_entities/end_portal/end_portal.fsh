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

in vec4 finScreen;

#include "libreblock:texture"
#include "libreblock:fog"

#define LAYERS 15

vec4 sampleTexture(uint texture, vec2 uvEnd, vec2 uv) {
    return getTexture(texture >> 28u, vec3(fract(uv) * uvEnd, float((texture >> 12u) & 0xFFFFu)), 0u);
}

vec3 layerColor(int layer) {
    float value = float(layer) / float(LAYERS);
    return vec3(0.1f + 0.4f * fract(value * 7.3f), 0.3f + 0.5f * fract(value * 3.1f), 0.5f + 0.5f * fract(value * 5.7f)) * (0.25f + 0.75f * (1.0f - value));
}

void main() {
    vec2 screen = finScreen.xy / finScreen.w * 0.5f + 0.5f;
    vec3 color = sampleTexture(uSkyTexture, uSkyUVEnd, screen * 2.0f).rgb * 0.075f;
    for (int layer = 1; layer <= LAYERS; layer++) {
        float scale = 4.5f - float(layer) * 0.25f;
        float angle = float(layer * layer * 4321 + layer * 9) * 2.0f;
        mat2 rotation = mat2(cos(angle), -sin(angle), sin(angle), cos(angle));
        vec2 uv = rotation * (screen * scale) + vec2(17.0f / float(layer), (2.0f + float(layer) / 1.5f) * uTime * 1.5f);
        color += sampleTexture(uPortalTexture, uPortalUVEnd, uv).rgb * layerColor(layer);
    }
    foutColor = vec4(color, 1.0f);
    fog_set();
}
