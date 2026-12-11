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

in vec4 finFar;

uniform vec4 uColor;
uniform vec2 uAngles;
uniform uint uOcclude;

void main() {
    foutColor = uColor;
    if (uOcclude == 0u) return;
    vec3 direction = normalize(finFar.xyz / finFar.w);
    float elevation = degrees(asin(clamp(direction.y, -1.0f, 1.0f)));
    float t = clamp((elevation - uAngles.x) / (uAngles.y - uAngles.x), 0.0f, 1.0f);
    foutColor.a = uColor.a * t * t * (3.0f - 2.0f * t);
}
