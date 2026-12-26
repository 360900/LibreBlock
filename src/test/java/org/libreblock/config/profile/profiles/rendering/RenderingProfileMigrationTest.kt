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

package org.libreblock.config.profile.profiles.rendering

import com.fasterxml.jackson.databind.node.ObjectNode
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.rendering.sky.cloud.CloudC
import org.libreblock.util.json.Jackson
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RenderingProfileMigrationTest {

    private fun migrate(distance: Double, layers: Int) = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("version" to 2, "sky" to mapOf("clouds" to mapOf("max_distance" to distance, "layers" to layers, "movement" to false))))
        .also { RenderingProfileManager.migrate(it) }["sky"]["clouds"]

    @Test
    fun `clouds are one layer without a distance limit by default`() {
        val clouds = RenderingProfile().sky.clouds
        assertEquals(1, clouds.layers)
        assertEquals(CloudC.UNLIMITED_DISTANCE, clouds.maxDistance)
        assertEquals(true, clouds.movement)
    }

    @Test
    fun `version 2 drops the stored old cloud defaults`() {
        val clouds = migrate(60.0, 3)
        assertNull(clouds["max_distance"])
        assertNull(clouds["layers"])
        assertEquals(false, clouds["movement"].asBoolean())
    }

    @Test
    fun `version 2 keeps changed cloud settings`() {
        val clouds = migrate(90.0, 2)
        assertEquals(90.0, clouds["max_distance"].asDouble())
        assertEquals(2, clouds["layers"].asInt())
    }
}
