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

#ifndef MINECRAFT_LIGHT_GLSL
#define MINECRAFT_LIGHT_GLSL

#define MINECRAFT_LIGHT_POWER 0.6
#define MINECRAFT_AMBIENT_LIGHT 0.4

layout(std140) uniform Lighting {
    vec3 Light0_Direction;
    vec3 Light1_Direction;
};

// how far each light is in front of the face
vec2 minecraft_compute_light(vec3 light0, vec3 light1, vec3 normal) {
    return vec2(dot(light0, normal), dot(light1, normal));
}

vec4 minecraft_mix_light_separate(vec2 light, vec4 color) {
    vec2 lit = max(light, vec2(0.0));
    return vec4(color.rgb * min(1.0, (lit.x + lit.y) * MINECRAFT_LIGHT_POWER + MINECRAFT_AMBIENT_LIGHT), color.a);
}

vec4 minecraft_mix_light(vec3 light0, vec3 light1, vec3 normal, vec4 color) {
    return minecraft_mix_light_separate(minecraft_compute_light(light0, light1, normal), color);
}

#endif
