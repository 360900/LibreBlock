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

uniform vec3 uLight0Direction;
uniform vec3 uLight1Direction;

// the face normal from the winding of the quad, which the meshes emit in emission order
float diffuse() {
    vec3 normal = normalize(cross(dFdx(finFragmentPosition), dFdy(finFragmentPosition)));
    if (!gl_FrontFacing) normal = -normal;
    return min(1.0f, (max(0.0f, dot(uLight0Direction, normal)) + max(0.0f, dot(uLight1Direction, normal))) * 0.6f + 0.4f);
}
