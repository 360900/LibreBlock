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
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:animation_sprite.glsl>

layout(location = 0) in float progress;
layout(location = 1) in vec2 texCoord0;

uniform sampler2D CurrentSprite;
uniform sampler2D NextSprite;

layout(location = 0) out vec4 fragColor;

void main() {
    float level = float(MipMapLevel);
    fragColor = mix(textureLod(CurrentSprite, texCoord0, level), textureLod(NextSprite, texCoord0, level), progress);
}
