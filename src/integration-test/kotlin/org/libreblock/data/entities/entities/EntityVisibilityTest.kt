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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamVisibility
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** entity/client-entities 55: invisible to the local player, for any entity. */
@Test(groups = ["entities"])
class EntityVisibilityTest {

    private fun invisiblePig(own: Team?, camera: Team?): Boolean {
        val renderer = EntityRendererTestUtil.create()
        val pig = renderer.createEntity(Pig)
        pig._uuid = UUID(1L, 2L)
        pig.setInvisible(true)
        own?.let { renderer.session.scoreboard.teams[it.name] = it; renderer.session.scoreboard.join(it, pig.uuid.toString()) }
        val player = renderer.session.camera.entity.unsafeCast<PlayerEntity>()
        camera?.let {
            renderer.session.scoreboard.teams[it.name] = it
            renderer.session.scoreboard.join(it, player.additional.name)
        }
        return pig.isVisibleTo(player)
    }

    fun `invisible mob without a team is hidden`() {
        assertFalse(invisiblePig(null, Team("own")))
    }

    fun `invisible mob of the own team that sees friendly invisibles is shown`() {
        val team = Team("own")
        assertTrue(invisiblePig(team, team))
    }

    fun `own team without friendly invisibles hides it`() {
        val team = Team("own", visibility = TeamVisibility(invisibleTeam = false))
        assertFalse(invisiblePig(team, team))
    }

    fun `other team hides it`() {
        assertFalse(invisiblePig(Team("own"), Team("other")))
    }
}
