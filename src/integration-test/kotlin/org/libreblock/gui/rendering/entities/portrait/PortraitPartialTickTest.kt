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

package org.libreblock.gui.rendering.entities.portrait

import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.model.code.EntityModels
import org.libreblock.gui.rendering.entities.renderer.living.mount.EquineRenderer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["entities", "rendering"])
class PortraitPartialTickTest {
    fun `mount portrait takes the current walk animation without changing world interpolation`() {
        val entities = EntityRendererTestUtil.create()
        val horse = entities.createEntity(Horse)
        horse.walk.update(0.8f, 1.0f, 1.0f)
        lateinit var renderer: EquineRenderer<Horse>
        horse.type.modelFactory = EntityModels.Factory<Horse>(Horse.identifier) { owner, entity ->
            EquineRenderer(owner, entity, EquineRenderer.HORSE_TYPE).also { renderer = it }
        }
        val portrait = EntityPortrait(entities, horse)
        horse.session.ticker.timer.withResidual(0.25f) {
            horse.renderInfo.draw()
            portrait.quads(EntityPortrait.Pose(0.0f, 0.0f, 0.0f))
            assertEquals(renderer.state.partial, 1.0f)
            assertEquals(renderer.state.walkPosition, 0.8f)
            assertEquals(renderer.state.walkSpeed, 0.8f)
            assertEquals(horse.renderInfo.partial, 0.25f)
        }
    }
}
