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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.MobSpawnerBlockEntity
import org.libreblock.data.entities.block.trial.TrialSpawnerBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityDisplay

/** The display mob of a mob spawner or trial spawner, drawn by the entities renderer under the spawner transform. */
class SpawnerDisplayRenderer(override val entity: BlockEntity, private val context: RenderContext) : BlockEntityRenderer {
    private val display = EntityDisplay()
    private var mob: Entity? = null
    private var id: String? = null
    private var data: JsonObject? = null

    override fun load() = Unit

    override fun unload() = remove()

    override fun drop() {
        context.queue += { remove() }
    }

    override fun draw() {
        val (id, previous, spin) = when (val entity = entity) {
            is MobSpawnerBlockEntity -> entity.prepareRender().let { Triple(entity.displayMob, entity.previousSpin, entity.spin) }
            is TrialSpawnerBlockEntity -> entity.prepareRender().let { Triple(entity.displayMob, entity.previousSpin, entity.spin) }
            else -> return
        }
        if (id != this.id) {
            remove()
            this.id = id
            mob = id?.let { create(it) }
        }
        val mob = this.mob ?: return
        val data = spawnData()?.map("entity")
        if (data !== this.data) {
            this.data = data
            name(mob, data)
        }
        val partial = BlockEntityRenderSystem.of(context).partial
        display.light = context.session?.world?.getLight(entity.position)
        display.draw(BlockEntityRenderLogic.spawnerTransform(BlockEntityRenderLogic.spawnerSpin(previous.toFloat(), spin.toFloat(), partial), mob.dimensions.x, mob.dimensions.y))
    }

    private fun create(id: String): Entity? {
        val entities = context.renderer[EntitiesRenderer] ?: return null
        val session = context.requireSession()
        val type = session.registries.entityType[id] ?: return null
        val position = Vec3d(entity.position.x + 0.5, entity.position.y + 0.4, entity.position.z + 0.5)
        val mob = runCatching { type.build(session, position, EntityRotation(0.0f, 0.0f), null, null)?.apply { init() } }.getOrNull() ?: return null
        fire(spawnData())?.let { mob.burningTime = it }
        entities.renderers += mob
        mob.renderer?.let { it.display = display; it.features -= it.hitbox } // a display, not a world entity
        data = null
        return mob
    }

    /** other/gaps-14 statements 19.1 and 19.2: the custom name, its visibility and the gate position of the spawn data. */
    private fun name(mob: Entity, data: JsonObject?) {
        mob.data[Entity.CUSTOM_NAME_DATA] = data?.get("CustomName")?.let { ChatComponent.of(it) }
        mob.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = data?.boolean("CustomNameVisible", false) ?: false
        display.position = gatePosition(data)
    }

    private fun spawnData() = when (val entity = entity) {
        is MobSpawnerBlockEntity -> entity.nextSpawnData?.raw
        is TrialSpawnerBlockEntity -> entity.nextSpawnData?.raw
        else -> null
    }

    private fun remove() {
        val mob = this.mob ?: return
        this.mob = null
        this.id = null
        context.renderer[EntitiesRenderer]?.renderers?.minusAssign(mob)
    }

    companion object {

        /** rendering/entity-flames 4.3: the display mob never ticks, so a positive `Fire` of its spawn data keeps it burning. */
        fun fire(spawnData: JsonObject?): Int? = spawnData?.map("entity")?.int("Fire", 0)?.toShort()?.toInt()?.takeIf { it > 0 }

        const val HORIZONTAL_LIMIT = 30000512.0
        const val VERTICAL_LIMIT = 20000000.0

        /** other/gaps-14 statement 19.2: the entity's `Pos`, clamped on load, or the world origin without one. */
        fun gatePosition(entity: JsonObject?): Vec3d {
            val pos = entity?.list("Pos")?.takeIf { it.size == 3 } ?: return Vec3d.EMPTY
            fun axis(index: Int, limit: Double) = ((pos[index] as? Number)?.toDouble() ?: 0.0).coerceIn(-limit, limit)
            return Vec3d(axis(0, HORIZONTAL_LIMIT), axis(1, VERTICAL_LIMIT), axis(2, HORIZONTAL_LIMIT))
        }
    }
}
