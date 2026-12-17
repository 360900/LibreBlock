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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.book.EnchantingTableBookRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.ApproxMath
import org.libreblock.util.math.SineTable
import java.util.Random
import kotlin.math.PI
import kotlin.math.sqrt

class EnchantingTableBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    var customName: ChatComponent? = null
    var open = 0.0f
        private set
    var previousOpen = 0.0f
        private set
    var rotation = 0.0f
        private set
    var previousRotation = 0.0f
        private set
    var targetRotation = 0.0f
        private set
    var flip = 0.0f
        private set
    var previousFlip = 0.0f
        private set
    var flipTarget = 0.0f
        private set
    var flipSpeed = 0.0f
        private set
    var time = 0

    override fun read(nbt: JsonObject) {
        customName = nbt["CustomName"]?.let { NbtComponents.of(it, session.languageView, session.registries) }
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer = EnchantingTableBookRenderer(this, context)

    fun setRotation(value: Float) {
        rotation = value
    }

    override fun tick() {
        previousOpen = open
        previousRotation = rotation

        val player = closestPlayer()
        if (player != null) {
            val position = player.physics.position
            targetRotation = ApproxMath.atan2(position.z - (this.position.z + 0.5), position.x - (this.position.x + 0.5)).toFloat()
            open += 0.1f
            if (open < 0.5f || RANDOM.nextInt(40) == 0) {
                val before = flipTarget
                do {
                    flipTarget += RANDOM.nextInt(4) - RANDOM.nextInt(4)
                } while (flipTarget == before)
            }
        } else {
            targetRotation += 0.02f
            open -= 0.1f
        }

        rotation = wrap(rotation)
        targetRotation = wrap(targetRotation)
        val delta = wrap(targetRotation - rotation)
        rotation += 0.4f * delta
        open = open.coerceIn(0.0f, 1.0f)
        time++

        previousFlip = flip
        val f = ((flipTarget - flip) * 0.4f).coerceIn(-0.2f, 0.2f)
        flipSpeed += (f - flipSpeed) * 0.9f
        flip += flipSpeed
    }

    private fun closestPlayer(): PlayerEntity? {
        val centerX = position.x + 0.5
        val centerY = position.y + 0.5
        val centerZ = position.z + 0.5
        var closest: PlayerEntity? = null
        var closestDistance = Double.MAX_VALUE
        session.world.entities.lock.acquire()
        try {
            for (entity in session.world.entities) {
                if (entity !is PlayerEntity || entity.gamemode == Gamemodes.SPECTATOR) continue
                val position = entity.physics.position
                val dx = position.x - centerX
                val dy = position.y - centerY
                val dz = position.z - centerZ
                val distance = dx * dx + dy * dy + dz * dz
                if (distance < 9.0 && distance < closestDistance) {
                    closest = entity
                    closestDistance = distance
                }
            }
        } finally {
            session.world.entities.lock.release()
        }
        return closest
    }

    fun bookY(partial: Float): Float = -(previousRotation + wrap(rotation - previousRotation) * partial)

    fun bookOpenness(partial: Float): Float {
        val t = time + partial
        val open = previousOpen + (this.open - previousOpen) * partial
        return (SineTable.sin((t * 0.02f).toDouble()) * 0.1f + 1.25f) * open
    }

    fun pageFlip(partial: Float, second: Boolean): Float {
        val f = previousFlip + (flip - previousFlip) * partial
        val value = (f + if (second) 0.75f else 0.25f).let { it - kotlin.math.floor(it) } * 1.6f - 0.3f
        return value.coerceIn(0.0f, 1.0f)
    }

    companion object : BlockEntityFactory<EnchantingTableBlockEntity> {
        override val identifier = minecraft("enchanting_table")
        private val RANDOM = Random()
        private val PI_F = PI.toFloat()
        private val TWO_PI_F = (2.0 * PI).toFloat()

        fun wrap(value: Float): Float {
            var result = value
            while (result >= PI_F) result -= TWO_PI_F
            while (result < -PI_F) result += TWO_PI_F
            return result
        }

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = EnchantingTableBlockEntity(session, position, state)
    }
}
