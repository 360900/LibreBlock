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

// rendering/terrain rule 96: where the nearest near-opaque depth q passes the depth test, write it as depth and cull the farthest bound to it

uniform sampler2D uBounds;
// (P[3][2], P[2][2], 1 for depth range -1..1 else 0)
uniform vec3 uOitDepth;

out vec4 foutColor;

void main() {
    vec4 bounds = texelFetch(uBounds, ivec2(gl_FragCoord.xy), 0);
    if (bounds.a <= 0.0f) discard;
    float d = (uOitDepth.z > 0.5f) ? (bounds.a - 0.5f) * 2.0f : bounds.a;
    gl_FragDepth = bounds.a;
    foutColor = vec4(bounds.r, min(bounds.g, uOitDepth.x / (d + uOitDepth.y)), bounds.b, bounds.a);
}
