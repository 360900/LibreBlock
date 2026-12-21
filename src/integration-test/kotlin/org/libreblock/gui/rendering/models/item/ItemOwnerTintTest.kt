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

package org.libreblock.gui.rendering.models.item

import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Item owner views read any living owner's scoreboard team and main arm. */
@Test(groups = ["rendering"])
class ItemOwnerTintTest {
    fun `team tint reads a non-player living owner`() {
        val renderer = EntityRendererTestUtil.create()
        val zombie = renderer.create(Zombie).entity
        zombie._uuid = java.util.UUID(0L, 1L)
        val gold = Team("gold", TeamFormatting(TextComponent("gold"), color = RGBColor(255, 170, 0)))
        renderer.session.scoreboard.teams["gold"] = gold
        renderer.session.scoreboard.join(gold, zombie.uuid.toString())
        assertEquals(EntityItemOwner(zombie).teamColor, 0xFFAA00)
    }

    fun `main hand reads any living owner's default right arm`() {
        val renderer = EntityRendererTestUtil.create()
        assertEquals(Arms.RIGHT, EntityItemOwner(renderer.create(ArmorStand).entity).mainArm)
    }
}
