/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.block

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.properties.DyedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import org.libreblock.util.math.SineTable
import kotlin.math.PI

class BeaconBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    data class Section(val color: RGBAColor, var height: Int = 1)

    var primaryEffect: ResourceLocation? = null
    var secondaryEffect: ResourceLocation? = null
    var customName: ChatComponent? = null
    var lock: Any? = null
    var levels = 0
    var cursor = Int.MIN_VALUE
    val working = mutableListOf<Section>()
    var published: List<Section> = emptyList()

    /** Drawn sections: empty while levels is 0 (block/entities, Beacon). */
    val beam: List<Section> get() = if (levels == 0) emptyList() else published

    override fun setBlockActionData(type: Int, data: Int) = Unit

    override fun read(nbt: JsonObject) {
        primaryEffect = effect(nbt["primary_effect"])
        secondaryEffect = effect(nbt["secondary_effect"])
        customName = nbt["CustomName"]?.let {
            try {
                NbtComponents.of(it, session.languageView, session.registries)
            } catch (error: Throwable) {
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not read beacon custom name: $error" }
                null
            }
        }
        lock = nbt["lock"]
    }

    private fun effect(value: Any?): ResourceLocation? {
        val id = (value as? String)?.let { runCatching { ResourceLocationUtil.identifier(it) }.getOrNull() } ?: return null
        return id.takeIf { it in EFFECTS }
    }

    override fun tick() {
        val world = session.world
        val minY = world.dimension.minY
        if (cursor == Int.MIN_VALUE) cursor = minY - 1
        val top = top()
        val time = world.time.age

        if (cursor < position.y) {
            working.clear()
            cursor = position.y - 1
        }
        var checked = 0
        while (checked < 10 && cursor + 1 <= top) {
            cursor++
            val state = world[cursor.let { BlockPosition(position.x, it, position.z) }]
            val color = beamColor(state)
            if (color != null) {
                if (working.size <= 1) {
                    working += Section(color)
                } else {
                    val last = working.last()
                    if (last.color == color) last.height++ else working += Section(blend(last.color, color))
                }
            } else {
                val last = working.lastOrNull()
                if (last == null || isDampened(state) && !isBedrock(state)) {
                    working.clear()
                    cursor = top
                    break
                }
                last.height++
            }
            checked++
        }

        if (time % 80L == 0L && published.isNotEmpty()) {
            levels = countLayers()
        }
        if (cursor >= top) {
            cursor = minY - 1
            published = working.map { Section(it.color, it.height) }
        }
    }

    private fun top(): Int {
        val world = session.world
        val map = world.chunks[position.chunkPosition]?.heightmaps?.get(WORLD_SURFACE) ?: return world.dimension.minY
        return map[((position.z and 0x0F) shl 4) or (position.x and 0x0F)] + world.dimension.minY
    }

    private fun beamColor(state: BlockState?): RGBAColor? {
        if (state == null) return null
        val path = state.block.identifier.path
        if (path == "beacon") return DyeColors.WHITE.rgb.rgba()
        if (!path.endsWith("_stained_glass") && !path.endsWith("_stained_glass_pane")) return null
        val dye = (state.block as? DyedBlock)?.color ?: DyeColors.NAME_MAP[path.substringBefore("_stained")]
        return dye?.rgb?.rgba()
    }

    private fun blend(a: RGBAColor, b: RGBAColor) = RGBAColor(
        (a.red + b.red) / 2, (a.green + b.green) / 2, (a.blue + b.blue) / 2, (a.alpha + b.alpha) / 2,
    )

    private fun isDampened(state: BlockState?): Boolean = (state?.stateFlags?.damp ?: 0) >= 15

    private fun isBedrock(state: BlockState?) = state?.block?.identifier?.path == "bedrock"

    private fun countLayers(): Int {
        val world = session.world
        var layers = 0
        for (layer in 1..4) {
            val y = position.y - layer
            if (y < world.dimension.minY) break
            for (x in position.x - layer..position.x + layer) {
                for (z in position.z - layer..position.z + layer) {
                    val state = world[BlockPosition(x, y, z)] ?: return layers
                    if (!state.isIn(session.tags, BEACON_BASE)) return layers
                }
            }
            layers++
        }
        return layers
    }

    /** Solid beam angle for a frame. */
    fun beamAngle(partial: Float): Float = ((session.world.time.age % 40L) + partial) * 2.25f - 45.0f

    fun beamRadius(scale: Float) = 0.2f * scale

    fun glowRadius(scale: Float) = 0.25f * scale

    fun visible(cameraDistance: Double, renderDistance: Int): Boolean = cameraDistance < renderDistance * 16.0

    companion object : BlockEntityFactory<BeaconBlockEntity> {
        override val identifier = minecraft("beacon")
        private val BEACON_BASE = minecraft("beacon_base_blocks")
        private const val WORLD_SURFACE = 1
        private val EFFECTS = setOf("speed", "haste", "resistance", "jump_boost", "strength", "regeneration").map { minecraft(it) }.toSet()

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = BeaconBlockEntity(session, position, state)
    }
}
