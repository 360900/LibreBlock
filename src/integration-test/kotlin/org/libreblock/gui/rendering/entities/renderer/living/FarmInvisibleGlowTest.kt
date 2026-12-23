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

package org.libreblock.gui.rendering.entities.renderer.living

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Mooshroom
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.entities.entities.animal.SnowGolem
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.OutlinedMeshFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.SheepRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration
import kotlin.time.TimeSource

/** Invisible glowing extra layers submit only their outlines. */
@Test(groups = ["entity_renderer", "rendering"])
class FarmInvisibleGlowTest {

    private fun <E : LivingEntity> render(factory: org.libreblock.data.registries.entities.EntityFactory<E>): LivingModelRenderer<E> {
        val entities = create()
        entities.context::tints.forceSet(TintManager(entities.context))
        val renderer = entities.create(factory).unsafeCast<LivingModelRenderer<E>>()
        val entity = renderer.entity
        entity.isInvisible = true
        entity.data[Entity.FLAGS_DATA] = entity.data.get(Entity.FLAGS_DATA, 0x00) or 0x40
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        TickTimer.GAME.withResidual(0.5f) { renderer.update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        return renderer
    }

    private fun outlines(renderer: LivingModelRenderer<*>): List<OutlinedMeshFeature> {
        val drawer = EntityDrawer(renderer.renderer)
        renderer.collect(drawer)
        drawer.prepare()
        val outlines = drawer.meshOutlines()
        assertTrue(outlines.all { it.second != 0 })
        return outlines.map { it.first }
    }

    fun `invisible glowing sheep adds only a black wool outline`() {
        val renderer = render(Sheep)
        val wool = renderer.opaque.draws.filter { it.name == SheepRenderer.WOOL[false].name }
        assertEquals(wool.size, 1)
        assertEquals(wool.single().mode, ModelDrawFeature.Mode.OUTLINE)
        assertEquals(wool.single().tint, ChatColors.BLACK.rgb())
        assertEquals(wool.single().overlay, renderer.layerOverlay)
        // Base sheep and wool outlines, no tinted wool copy or undercoat.
        assertEquals(renderer.opaque.draws.size, 2)
        assertTrue(renderer.opaque.draws.none { it.name == SheepRenderer.UNDERCOAT.name })
    }

    fun `invisible glowing mooshroom submits only mushroom outlines`() {
        val renderer = render(Mooshroom)
        val mushrooms = renderer.features.filterIsInstance<BlockFeature>()
        assertEquals(mushrooms.size, 3)
        assertTrue(mushrooms.all { it.state != null })
        assertTrue(mushrooms.all { it.outlineOnly })
        val outlined = outlines(renderer)
        assertEquals(outlined.size, mushrooms.size)
        assertTrue(outlined.containsAll(mushrooms))
    }

    fun `invisible glowing snow golem submits only a pumpkin outline`() {
        val renderer = render(SnowGolem)
        assertTrue(renderer.entity.unsafeCast<SnowGolem>().hasPumpkinHat)
        val pumpkin = renderer.features.filterIsInstance<BlockFeature>().single()
        assertNotNull(pumpkin.state)
        assertTrue(pumpkin.outlineOnly)
        val outlined = outlines(renderer)
        assertEquals(outlined.size, 1)
        assertSame(outlined.single(), pumpkin)
    }
}
