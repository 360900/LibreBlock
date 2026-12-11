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

layout (location = 0) in vec3 vinPosition;
layout (location = 1) in vec2 vinUV;
layout (location = 2) in float vinTexture;
layout (location = 3) in vec3 vinColor;
layout (location = 4) in float vinAlpha;

#include "libreblock:animation"

uniform mat4 uMatrix;
uniform mat4 uModel;

out vec3 finPosition;
out vec4 finColor;

void main() {
    vec4 position = uModel * vec4(vinPosition, 1.0f);
    gl_Position = uMatrix * position;
    finPosition = position.xyz;
    finColor = vec4(vinColor, vinAlpha);
    setTexture(vinUV, vinTexture);
}
