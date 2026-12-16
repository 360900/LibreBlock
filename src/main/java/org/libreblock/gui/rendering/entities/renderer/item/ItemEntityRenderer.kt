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

package org.libreblock.gui.rendering.entities.renderer.item

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.registries.identified.Identified
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.protocol.network.session.play.tick.TickTimer
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Behavior 90: the item entity, its bob, spin and item cluster at the ground display context. */
class ItemEntityRenderer(renderer: EntitiesRenderer, entity: ItemEntity) : EntityRenderer<ItemEntity>(renderer, entity) {
    val item = object : ItemFeature(this@ItemEntityRenderer, null, DisplayPositions.GROUND, lift = true) {
        override fun owner() = object : EntityItemOwner(entity) {
            override val visualYaw get() = 180.0f - Math.toDegrees(ItemCluster.spin(entity.age + partial, bobOffset).toDouble()).toFloat()
        }
    }.register()

    /** Drawn once per item entity from its own random source, 0 inclusive through 2π exclusive (rendering/entity-models behavior 90). */
    val bobOffset get() = entity.bobOffset
    override val shadowRadius get() = ItemCluster.SHADOW
    override val shadowStrength get() = ItemCluster.SHADOW_STRENGTH
    override val showsName get() = item.hasLayers
    private var partial = 0.0f

    init {
        entity::stack.observe(this, true) { item.stack = it?.takeIf { stack -> stack.count > 0 } }
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        partial = ((time - entity.lastTickTime) / TickTimer.GAME.interval).toFloat().coerceIn(0.0f, 1.0f)
        super.update(time, delta)
    }

    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)
        val age = entity.age + partial
        matrix.translateYAssign(ItemCluster.bob(age, bobOffset))
        matrix.rotateYAssign(ItemCluster.spin(age, bobOffset))
    }


    companion object : RegisteredEntityModelFactory<ItemEntity>, Identified {
        override val identifier get() = ItemEntity.identifier

        override fun create(renderer: EntitiesRenderer, entity: ItemEntity) = ItemEntityRenderer(renderer, entity)
    }
}
