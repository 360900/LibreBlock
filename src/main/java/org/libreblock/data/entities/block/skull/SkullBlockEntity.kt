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

package org.libreblock.data.entities.block.skull

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.SkullBlockEntityRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SkullBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    var profile: Any? = null
    var noteBlockSound: String? = null
    var customName: ChatComponent? = null
    var animationTime = 0

    private val powered get() = state.getOrNull(BlockProperties.POWERED) == true
    private val dragon get() = state.block.identifier.path.let { it == "dragon_head" || it == "dragon_wall_head" }
    private val piglin get() = state.block.identifier.path.let { it == "piglin_head" || it == "piglin_wall_head" }

    override fun read(nbt: JsonObject) {
        profile = nbt["profile"]?.takeIf { runCatching { DataFormCodec.checkProfileProperties(DataFormCodec.profile(it).properties) }.isSuccess }
        noteBlockSound = nbt.stringOrNull("note_block_sound")
        customName = nbt["custom_name"]?.let { NbtComponents.of(it, session.languageView, session.registries) }
    }

    override fun tick() {
        if (powered) animationTime++
    }

    private fun time(partial: Float): Float = if (powered) animationTime + partial else animationTime.toFloat()

    private fun angle(partial: Float): Float = time(partial) * PI.toFloat() * 0.2f

    fun dragonJaw(partial: Float): Float = (sin(angle(partial).toDouble()) + 1.0).toFloat() * 0.2f

    fun piglinRightEar(partial: Float): Float = (cos(angle(partial).toDouble()) + 2.5).toFloat() * 0.2f

    fun piglinLeftEar(partial: Float): Float {
        val b = angle(partial) * 1.2f
        return -((cos(b.toDouble()) + 2.5).toFloat() * 0.2f)
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer = SkullBlockEntityRenderer(this, context)

    fun animation(partial: Float): Animation? = when {
        dragon -> Animation(dragonJaw(partial), 0.0f, 0.0f)
        piglin -> Animation(0.0f, piglinRightEar(partial), piglinLeftEar(partial))
        else -> null
    }

    data class Animation(val jaw: Float, val rightEar: Float, val leftEar: Float)

    companion object : BlockEntityFactory<SkullBlockEntity> {
        override val identifier = minecraft("skull")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SkullBlockEntity(session, position, state)
    }
}
