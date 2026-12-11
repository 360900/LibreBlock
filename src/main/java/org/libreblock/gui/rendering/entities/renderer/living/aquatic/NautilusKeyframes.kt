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

package org.libreblock.gui.rendering.entities.renderer.living.aquatic

/** The nautilus swimming table of rendering/entity-models (keyframe tables), verbatim in the spec notation. */
object NautilusKeyframes {
    const val SWIMMING = """`body` scale 0:(1,1,1)L; 0.5:(1,1,1.2)L; 0.75:(1,1,0.9)L; 0.875:(1,1,1)L; 1.0:(1,1,1)L. `upper mouth` rotation 0:(0,0,0)L; 0.5:(30,0,0)L; 0.75:(0,0,0)L; 0.875:(0,0,0)L; 1.0:(0,0,0)L; `upper mouth` scale 0:(1,1,1)L; 0.5:(1,1,1.4)L; 0.75:(1,1,0.9)L; 0.875:(1,1,1)L; 1.0:(1,1,1)L. `inner mouth` scale 0:(1,1,1)L; 0.5:(0.8,0.8,1)L; 0.75:(1,1,0.9)L; 0.875:(1,1,1)L; 1.0:(1,1,1)L. `lower mouth` rotation 0:(0,0,0)L; 0.5:(−30,0,0)L; 0.75:(0,0,0)L; 0.875:(0,0,0)L; 1.0:(0,0,0)L; `lower mouth` scale 0:(1,1,1)L; 0.5:(1,1,1.4)L; 0.75:(1,1,0.9)L; 0.875:(1,1,1)L; 1.0:(1,1,1)L."""
}
