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
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.particle.*
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** Drip base of spec `rendering/particles`, rule 83. */
abstract class DripParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, val fluid: FluidKind, val glowing: Boolean) : BillboardParticle(session, x, y, z, null, random) {

    init {
        setSize(0.01f, 0.01f)
        gravity = 0.06f
    }

    override fun light(partial: Float) = if (glowing) ParticleLight.block15(super.light(partial)) else super.light(partial)

    protected open fun preMove() {
        countDownOrRemove()
    }

    protected open fun postMove() = Unit

    override fun tick() {
        savePrevious()
        preMove()
        if (removed) return
        velocityY -= gravity
        move(velocityX, velocityY, velocityZ)
        postMove()
        if (removed) return
        velocityX *= 0.98
        velocityY *= 0.98
        velocityZ *= 0.98
        if (fluid == FluidKind.NONE) return
        val position = blockPosition
        val content = ParticleWorld.fluid(session, position)
        if (content.kind == fluid && y < position.y + ParticleWorld.height(content)) remove()
    }
}

/** A hanging drip, rules 84 and 85; [cooling] gives the lava colors. */
class HangingDripParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, fluid: FluidKind, glowing: Boolean, val child: ResourceLocation, val cooling: Boolean = false) : DripParticle(session, x, y, z, random, fluid, glowing) {

    init {
        gravity *= 0.02f
        lifetime = 40
    }

    override fun preMove() {
        if (cooling) color(1.0f, 16.0f / (40 - lifetime + 16), 4.0f / (40 - lifetime + 8))
        if (lifetime <= 0) {
            remove()
            insert(child, x, y, z, velocityX, velocityY, velocityZ)
            return
        }
        lifetime--
    }

    override fun postMove() {
        velocityX *= 0.02
        velocityY *= 0.02
        velocityZ *= 0.02
    }
}

/** A falling drip, rule 86, with an optional landing child and landing sound. */
class FallingDripParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, fluid: FluidKind, glowing: Boolean, val child: ResourceLocation?, val sound: ResourceLocation? = null, offset: Float = 0.2f) : DripParticle(session, x, y, z, random, fluid, glowing) {

    init {
        lifetime = (64.0f / (random.nextFloat() * 0.8f + offset)).toInt()
    }

    override fun postMove() {
        if (!onGround) return
        remove()
        child?.let { insert(it, x, y, z) }
        sound?.let { ParticleWorld.play(session, it, position, SoundCategories.BLOCK, 0.3f + 0.7f * random.nextFloat(), 1.0f) }
    }
}

/** A landed drip, rule 87. */
class LandedDripParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, fluid: FluidKind, glowing: Boolean) : DripParticle(session, x, y, z, random, fluid, glowing) {

    init {
        lifetime = (16.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt()
    }
}

object DripParticles {
    private val LAVA_RED = 1.0f
    private val LAVA_GREEN = 0.2857143f
    private val LAVA_BLUE = 0.083333336f
    private val TEAR = floatArrayOf(0.51171875f, 0.03125f, 0.890625f)

    private fun <T : DripParticle> T.with(spawn: ParticleSpawn, sprites: ParticleSprites, red: Float? = null, green: Float = 0.0f, blue: Float = 0.0f): T {
        pickSprite(sprites, spawn.engine)
        if (red != null) color(red, green, blue)
        return this
    }

    private fun hang(spawn: ParticleSpawn, fluid: FluidKind, glowing: Boolean, child: String, cooling: Boolean = false) = HangingDripParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.own, fluid, glowing, minecraft(child), cooling)

    private fun fall(spawn: ParticleSpawn, fluid: FluidKind, glowing: Boolean, child: String?, sound: String? = null, offset: Float = 0.2f) = FallingDripParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.own, fluid, glowing, child?.let { minecraft(it) }, sound?.let { minecraft(it) }, offset)

    private fun land(spawn: ParticleSpawn, fluid: FluidKind, glowing: Boolean) = LandedDripParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.own, fluid, glowing)

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "dripping_water" to { hang(it, FluidKind.WATER, false, "falling_water").with(it, ParticleSprites.DRIP_HANG, 0.2f, 0.3f, 1.0f) },
        "falling_water" to { fall(it, FluidKind.WATER, false, "splash").with(it, ParticleSprites.DRIP_FALL, 0.2f, 0.3f, 1.0f) },
        "dripping_dripstone_water" to { hang(it, FluidKind.WATER, false, "falling_dripstone_water").with(it, ParticleSprites.DRIP_HANG, 0.2f, 0.3f, 1.0f) },
        "falling_dripstone_water" to { fall(it, FluidKind.WATER, false, "splash", "block.pointed_dripstone.drip_water").with(it, ParticleSprites.DRIP_FALL, 0.2f, 0.3f, 1.0f) },
        "dripping_lava" to { hang(it, FluidKind.LAVA, true, "falling_lava", cooling = true).with(it, ParticleSprites.DRIP_HANG) },
        "falling_lava" to { fall(it, FluidKind.LAVA, true, "landing_lava").with(it, ParticleSprites.DRIP_FALL, LAVA_RED, LAVA_GREEN, LAVA_BLUE) },
        "landing_lava" to { land(it, FluidKind.LAVA, true).with(it, ParticleSprites.DRIP_LAND, LAVA_RED, LAVA_GREEN, LAVA_BLUE) },
        "dripping_dripstone_lava" to { hang(it, FluidKind.LAVA, true, "falling_dripstone_lava", cooling = true).with(it, ParticleSprites.DRIP_HANG) },
        "falling_dripstone_lava" to { fall(it, FluidKind.LAVA, true, "landing_lava", "block.pointed_dripstone.drip_lava").with(it, ParticleSprites.DRIP_FALL, LAVA_RED, LAVA_GREEN, LAVA_BLUE) },
        "dripping_honey" to { hang(it, FluidKind.NONE, false, "falling_honey").apply { gravity *= 0.01f; lifetime = 100 }.with(it, ParticleSprites.DRIP_HANG, 0.622f, 0.508f, 0.082f) },
        "falling_honey" to { fall(it, FluidKind.NONE, false, "landing_honey", "block.beehive.drip").apply { gravity = 0.01f }.with(it, ParticleSprites.DRIP_FALL, 0.582f, 0.448f, 0.082f) },
        "landing_honey" to { land(it, FluidKind.NONE, false).with(it, ParticleSprites.DRIP_LAND, 0.522f, 0.408f, 0.082f).apply { lifetime = (128.0f / (it.engine.nextFloat() * 0.8f + 0.2f)).toInt() } },
        "falling_nectar" to { fall(it, FluidKind.NONE, false, null).with(it, ParticleSprites.DRIP_FALL, 0.92f, 0.782f, 0.72f).apply { gravity = 0.007f; lifetime = (16.0f / (it.engine.nextFloat() * 0.8f + 0.2f)).toInt() } },
        "falling_spore_blossom" to { fall(it, FluidKind.NONE, false, null, offset = 0.1f).apply { gravity = 0.005f }.with(it, ParticleSprites.DRIP_FALL, 0.32f, 0.5f, 0.22f) },
        "dripping_obsidian_tear" to { hang(it, FluidKind.NONE, true, "falling_obsidian_tear").apply { gravity *= 0.01f; lifetime = 100 }.with(it, ParticleSprites.DRIP_HANG, TEAR[0], TEAR[1], TEAR[2]) },
        "falling_obsidian_tear" to { fall(it, FluidKind.NONE, true, "landing_obsidian_tear").apply { gravity = 0.01f }.with(it, ParticleSprites.DRIP_FALL, TEAR[0], TEAR[1], TEAR[2]) },
        "landing_obsidian_tear" to { land(it, FluidKind.NONE, true).with(it, ParticleSprites.DRIP_LAND, TEAR[0], TEAR[1], TEAR[2]).apply { lifetime = (28.0f / (it.engine.nextFloat() * 0.8f + 0.2f)).toInt() } },
    )
}
