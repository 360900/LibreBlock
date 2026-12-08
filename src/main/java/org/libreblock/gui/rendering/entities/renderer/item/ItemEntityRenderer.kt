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

import de.bixilon.kutil.math.MathConstants.PIf
import de.bixilon.kutil.math.Trigonometry.sin
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.registries.identified.Identified
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class ItemEntityRenderer(renderer: EntitiesRenderer, entity: ItemEntity) : EntityRenderer<ItemEntity>(renderer, entity) {
    val item = ItemFeature(this, null, DisplayPositions.GROUND).register()
    private var floating = 0.0f
    private var rotation = 0.0f

    init {
        entity::stack.observe(this, true) { item.stack = it }
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        updateFloatingRotation(delta)
        super.update(time, delta)
    }

    private fun updateFloatingRotation(delta: Duration) {
        floating += (delta / 3.seconds).toFloat()
        if (floating > 1.0f) floating %= 1.0f

        rotation += (delta / CIRCLE.toDouble().seconds).toFloat()
        if (rotation > 1.0f) rotation %= 1.0f
    }

    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)

        this.matrix.apply {
            translateYAssign(sin(floating * CIRCLE) * 0.1f + 0.1f)
            rotateYAssign(rotation * CIRCLE)
        }
    }


    companion object : RegisteredEntityModelFactory<ItemEntity>, Identified {
        const val CIRCLE = PIf * 2.0f
        override val identifier get() = ItemEntity.identifier

        override fun create(renderer: EntitiesRenderer, entity: ItemEntity) = ItemEntityRenderer(renderer, entity)
    }
}
