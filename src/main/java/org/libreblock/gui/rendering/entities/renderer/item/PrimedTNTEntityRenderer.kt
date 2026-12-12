/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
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
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.identified.Identified
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.block.flashing.FlashingBlockFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.protocol.network.session.play.tick.TickTimer
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Behavior 85: primed TNT with its swell and white flash; the carried block state is not known on the client, so the TNT default state is drawn. */
class PrimedTNTEntityRenderer(renderer: EntitiesRenderer, entity: PrimedTNT) : EntityRenderer<PrimedTNT>(renderer, entity) {
    val block = FlashingBlockFeature(this, renderer.session.registries.block[MinecraftBlocks.TNT]?.states?.default).register()

    override fun update(time: ValueTimeMark, delta: Duration) {
        super.update(time, delta)
        val partial = ((time - entity.lastTickTime) / TickTimer.GAME.interval).toFloat().coerceIn(0.0f, 1.0f)
        val fuse = fuseRemaining(entity.fuseTime, partial)
        block.transform = MMat4f(matrix).apply { TNTRenderLogic.transform(this, fuse) }
        block.flash = if (TNTRenderLogic.flashes(fuse)) TNTRenderLogic.FLASH else 0.0f
    }


    companion object : RegisteredEntityModelFactory<PrimedTNT>, Identified {
        override val identifier get() = PrimedTNT.identifier

        override fun create(renderer: EntitiesRenderer, entity: PrimedTNT) = PrimedTNTEntityRenderer(renderer, entity)

        /** Fuse remaining: the fuse plus one minus the partial tick. */
        fun fuseRemaining(fuse: Int, partial: Float) = fuse + 1.0f - partial
    }
}
