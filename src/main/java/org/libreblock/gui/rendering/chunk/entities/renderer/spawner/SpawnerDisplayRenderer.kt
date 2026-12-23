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

package org.libreblock.gui.rendering.chunk.entities.renderer.spawner

import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.MobSpawnerBlockEntity
import org.libreblock.data.entities.block.trial.TrialSpawnerBlockEntity
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityDisplay
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels

/** The spinning entity of a mob or trial spawner, submitted by a private entity renderer under the spawner transform. */
class SpawnerDisplayRenderer(override val entity: BlockEntity, private val context: RenderContext) : BlockEntityRenderer {
    private val display = EntityDisplay()
    private var renderer: EntityRenderer<*>? = null

    override fun load() = Unit

    override fun unload() = remove()

    override fun drop() {
        context.queue += { remove() }
    }

    override fun draw() {
        val (spawn, previous, spin) = when (val entity = entity) {
            is MobSpawnerBlockEntity -> entity.prepareRender().let { Triple(entity.displayEntity, entity.previousSpin, entity.spin) }
            is TrialSpawnerBlockEntity -> {
                entity.prepareRender()
                Triple(entity.displayEntity?.takeIf { entity.displaysMob }, entity.previousSpin, entity.spin)
            }
            else -> return
        }
        val entities = context.renderer[EntitiesRenderer]
        if (spawn == null || entities == null) return remove()
        val mob = spawn.entity
        if (mob !== renderer?.entity) {
            remove()
            display.position = spawn.position
            renderer = entities.renderers.create(mob)?.also {
                it.display = display
                it.features -= it.hitbox
            }
        }
        val renderer = renderer ?: return
        display.light = BlockStateForms.light(entity.session.world.getLight(entity.position), entity.state)
        val rotation = BlockEntityRenderLogic.spawnerSpin(previous, spin, BlockEntityRenderSystem.of(context).partial)
        display.draw(BlockEntityRenderLogic.spawnerTransform(rotation, mob.dimensions.x, mob.dimensions.y))
        // The block passed its own gate, so a zero-sized marker draws here too.
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.enqueueUnload()
        renderer.update(entities.time)
        renderer.enqueueUnload()
        renderer.collect(entities.drawer)
    }

    private fun remove() {
        renderer?.unload()
        renderer = null
    }
}
