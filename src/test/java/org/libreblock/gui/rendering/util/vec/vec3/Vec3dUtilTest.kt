/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.util.vec.vec3

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.raycastDistance

class Vec3dUtilTest {

    @Test
    fun `axis aligned raycast step`() {
        assertEquals(0.40001, MVec3d(0.4, 119.52, 0.4).raycastDistance(Vec3d(0.0, 0.0, -1.0)), 1.0E-9)
        assertEquals(0.60001, MVec3d(0.4, 119.52, 0.4).raycastDistance(Vec3d(1.0, 0.0, 0.0)), 1.0E-9)
    }
}
