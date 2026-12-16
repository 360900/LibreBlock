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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.entities.entities.item.OminousItemSpawner
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.wrapDegrees
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.protocol.network.session.play.tick.TickTimer
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Behavior 85: the ominous item spawner, a growing and spinning item cluster at full-bright light; no shadow. */
class OminousItemSpawnerRenderer(renderer: EntitiesRenderer, entity: OminousItemSpawner) : EntityRenderer<OminousItemSpawner>(renderer, entity) {
    override val showsName get() = false
    val item = ItemFeature(this, null, DisplayPositions.GROUND).register().apply { light = LIGHT }
    private var partial = 0.0f

    init {
        entity::item.observe(this, true) { item.stack = it?.takeIf { stack -> stack.count > 0 } }
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        partial = ((time - entity.lastTickTime) / TickTimer.GAME.interval).toFloat().coerceIn(0.0f, 1.0f)
        super.update(time, delta)
    }

    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)
        transform(matrix, entity.age + partial)
    }


    companion object : RegisteredEntityModelFactory<OminousItemSpawner>, Identified {
        const val GROWTH = 50.0f
        const val SPIN = 40.0f

        /** Full-bright 15728880: block and sky light 15. */
        val LIGHT = LightLevel.MAX

        override val identifier get() = OminousItemSpawner.identifier

        override fun create(renderer: EntitiesRenderer, entity: OminousItemSpawner) = OminousItemSpawnerRenderer(renderer, entity)

        /** The Y turn in degrees: (a × 40) wrapped to −180 through 180. */
        fun spin(age: Float) = wrapDegrees(age * SPIN)

        /** Scale a/50 while a is at most 50, then the Y turn. */
        fun transform(matrix: MMat4f, age: Float) {
            if (age <= GROWTH) matrix.scaleAssign(Vec3f(age / GROWTH))
            matrix.rotateYAssign(rad(spin(age)))
        }
    }
}
