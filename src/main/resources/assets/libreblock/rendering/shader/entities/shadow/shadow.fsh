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

#include "libreblock:transparency"

uniform uint uTexture;
uniform float uTextureLayer;
uniform vec2 uUVEnd;

in vec2 finUV;
in float finAlpha;

#include "libreblock:texture"
#include "libreblock:fog"

// uTexture is a texture handle (ShadowRegister.Sampling), so the texture's own filtering and addressing apply
void main() {
    foutColor = getTexture(uTexture, vec3(clamp(finUV, 0.0f, 1.0f) * uUVEnd, uTextureLayer), 0u) * vec4(1.0f, 1.0f, 1.0f, finAlpha);
    fog_set();
    transparency_output();
}
