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


package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.SnowGolem
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** protocol/entity-metadata section 6: the snow golem flags default to 0x10, so a golem without synced flags wears its pumpkin (rendering/entity-models behavior 95). */
@Test(groups = ["entities"])
class SnowGolemTest {

    private fun create(): SnowGolem {
        val session = createSession()
        return SnowGolem(session, EntityType(SnowGolem.identifier, null, 0.7f, 1.9f, factory = SnowGolem), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY).apply { init() }
    }

    fun `pumpkin by default`() {
        assertTrue(create().hasPumpkinHat)
    }

    fun `sheared golem has no pumpkin`() {
        val golem = create()
        golem.data[SnowGolem.FLAGS_DATA] = 0x00.toByte()
        assertFalse(golem.hasPumpkinHat)
        golem.data[SnowGolem.FLAGS_DATA] = 0x10.toByte()
        assertTrue(golem.hasPumpkinHat)
    }
}
