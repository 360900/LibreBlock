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
layout (location = 1) in float vinBrightness;

uniform mat4 uViewProjectionMatrix;
uniform vec3 uCamera;
uniform vec3 uOrigin;
uniform vec4 uCloudsColor;

out float finDistance;
out vec4 finColor;

void main() {
    vec3 relative = vec3(vinPosition.x * 12.0f, vinPosition.y * 4.0f, vinPosition.z * 12.0f) + uOrigin;
    gl_Position = uViewProjectionMatrix * vec4(uCamera + relative, 1.0f);
    finDistance = length(relative);
    finColor = vec4(uCloudsColor.rgb * vinBrightness, uCloudsColor.a);
}
