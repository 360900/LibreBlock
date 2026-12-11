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

in float finDistance;
in vec4 finColor;

uniform float uFogEnd;

void main() {
    float fog = uFogEnd <= 0.0f ? 1.0f : clamp(finDistance / uFogEnd, 0.0f, 1.0f);
    foutColor = vec4(finColor.rgb, finColor.a * (1.0f - fog));
    if (foutColor.a <= 0.0f) discard;
}
