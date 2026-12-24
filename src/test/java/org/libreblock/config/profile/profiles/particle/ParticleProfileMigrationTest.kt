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

package org.libreblock.config.profile.profiles.particle

import com.fasterxml.jackson.databind.node.ObjectNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.particle.ParticleEngine
import org.libreblock.gui.rendering.particle.ParticleGroups
import org.libreblock.util.json.Jackson

class ParticleProfileMigrationTest {
    private fun migrate(profile: String) = (Jackson.MAPPER.readTree(profile) as ObjectNode).also { ParticleProfileManager.migrate(it) }

    @Test
    fun `the default limit is what all groups hold`() {
        assertEquals(65536, ParticleProfile().maxAmount)
        assertEquals(ParticleGroups.entries.size * ParticleEngine.MAX_GROUP_SIZE, ParticleProfile().maxAmount)
    }

    @Test
    fun `the old stored default is dropped, any other limit stays`() {
        assertEquals(null, migrate("""{"version": 1, "max_amount": 50000}""")["max_amount"])
        assertEquals(20000, migrate("""{"version": 1, "max_amount": 20000}""")["max_amount"].asInt())
        assertEquals(50000, migrate("""{"version": 2, "max_amount": 50000}""")["max_amount"].asInt())
    }
}
