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

package org.libreblock.gui.rendering.particle.types

import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.ParticleProvider
import org.libreblock.gui.rendering.particle.ParticleSprites
import org.libreblock.gui.rendering.particle.ParticleWorld
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** Bubble base of spec `rendering/particles`, rule 28. */
abstract class BubbleBaseParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random, maxLifetime: Float = 8.0f) : BillboardParticle(session, x, y, z, null, random) {

    init {
        setSize(0.02f, 0.02f)
        quadSize *= random.nextFloat() * 0.6f + 0.2f
        this.velocityX = velocityX * 0.2 + (random.nextFloat() * 2.0f - 1.0f) * 0.02f
        this.velocityY = velocityY * 0.2 + (random.nextFloat() * 2.0f - 1.0f) * 0.02f
        this.velocityZ = velocityZ * 0.2 + (random.nextFloat() * 2.0f - 1.0f) * 0.02f
        lifetime = (maxLifetime / (random.nextFloat() * 0.8f + 0.2f)).toInt()
    }

    protected fun inWater() = ParticleWorld.isWater(ParticleWorld.fluid(session, blockPosition))
}

/** `minecraft:bubble`, rule 29. */
class BubbleParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : BubbleBaseParticle(session, x, y, z, velocityX, velocityY, velocityZ, random) {

    override fun tick() {
        savePrevious()
        if (!countDownOrRemove()) return
        velocityY += 0.002
        move(velocityX, velocityY, velocityZ)
        velocityX *= 0.85
        velocityY *= 0.85
        velocityZ *= 0.85
        if (!inWater()) remove()
    }
}

/** `minecraft:bubble_column_up`, rule 30. */
class BubbleColumnUpParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random, val popChance: Float) : BubbleBaseParticle(session, x, y, z, velocityX, velocityY, velocityZ, random, 40.0f) {

    init {
        gravity = -0.125f
        friction = 0.85f
    }

    override fun tick() {
        super.tick()
        if (removed || inWater()) return
        remove()
        if (session.world.random.nextFloat() >= popChance) return
        insert(BUBBLE_POP, x, y, z, alwaysVisible = true)
        ParticleWorld.play(session, POP_SOUND, position, SoundCategories.BLOCK, 1.0f, 1.0f)
    }

    companion object {
        val BUBBLE_POP = minecraft("bubble_pop")
        val POP_SOUND = minecraft("block.bubble_column.bubble_pop")
    }
}

/** `minecraft:sulfur_bubbles`, rule 31. */
class SulfurBubbleParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, random: Random) : BillboardParticle(session, x, y, z, null, random) {
    val sizeStart: Float
    val startY = y
    val endY = y + 3.0
    var lastY = y

    init {
        gravity = -0.04f
        friction = 0.85f
        setSize(0.02f, 0.02f)
        this.velocityX = velocityX * 0.2 + (random.nextFloat() * 2.0f - 1.0f) * 0.02f
        this.velocityZ = velocityY * 0.2 + (random.nextFloat() * 2.0f - 1.0f) * 0.02f
        this.velocityY = 0.0
        sizeStart = 0.02f + 0.02f * random.nextFloat()
        quadSize = sizeStart
        lifetime = Int.MAX_VALUE
    }

    override fun tick() {
        super.tick()
        if (removed) return
        val fluid = ParticleWorld.fluid(session, blockPosition)
        if (!ParticleWorld.isWater(fluid) || !fluid.source || y >= endY || y <= lastY) {
            remove()
            return
        }
        velocityX += random.nextFloat() * WIGGLE * (if (random.nextBoolean()) 1.0f else -1.0f) * 0.5f
        velocityZ += random.nextFloat() * WIGGLE * (if (random.nextBoolean()) 1.0f else -1.0f) * 0.5f
        move(velocityX, 0.0, velocityZ)
        quadSize = (sizeStart + (y - startY) / 3.0 * (0.15f - sizeStart)).toFloat()
        lastY = y
    }

    private companion object {
        const val WIGGLE = 0.003f
    }
}

/** `minecraft:bubble_pop`, rule 32. */
class BubblePopParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random) : BillboardParticle(session, x, y, z, null, random) {

    init {
        lifetime = 4
        gravity = 0.008f
        setVelocity(velocityX, velocityY, velocityZ)
        spriteFromAge(ParticleSprites.BUBBLE_POP)
    }

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        velocityY -= gravity
        move(velocityX, velocityY, velocityZ)
        spriteFromAge(ParticleSprites.BUBBLE_POP)
    }
}

object BubbleParticles {
    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "bubble" to { BubbleParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own).apply { pickSprite(ParticleSprites.BUBBLE, it.engine) } },
        "bubble_column_up" to { BubbleColumnUpParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own, it.float("pop_chance")).apply { pickSprite(ParticleSprites.BUBBLE, it.engine) } },
        "sulfur_bubbles" to { SulfurBubbleParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.own).apply { pickSprite(ParticleSprites.BUBBLE_WHITE, it.engine) } },
        "bubble_pop" to { BubblePopParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own) },
    )
}
