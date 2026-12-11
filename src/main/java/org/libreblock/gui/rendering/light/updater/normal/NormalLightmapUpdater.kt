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

package org.libreblock.gui.rendering.light.updater.normal

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.fog.FogCalculator
import org.libreblock.gui.rendering.light.LightmapBuffer
import org.libreblock.gui.rendering.light.updater.LightmapUpdater
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.LegacyRandom

/** The light texture of rendering/sky, rules 59 to 66, rebuilt once per client tick. */
class NormalLightmapUpdater(
    private val session: PlaySession,
    private val context: RenderContext,
) : LightmapUpdater {
    private val profile = context.environment.profiles.rendering
    private val clock = LightTextureClock()
    private val random = LegacyRandom(System.nanoTime())
    private var flicker = 0.0f

    init {
        session.ticker += Runnable { tick() }
    }

    private fun tick() {
        flicker = LightTexture.flicker(flicker, random.nextFloat(), random.nextFloat(), random.nextFloat(), random.nextFloat())
        clock.tick()
    }

    private fun inputs(): LightTexture.Inputs {
        val environment = session.world.environment
        val player = session.player
        val living = session.camera.entity as? LivingEntity
        val darkness = if (player.effects[VisionEffect.Darkness] != null) 1.0f else 0.0f
        val nightVision = player.effects[VisionEffect.NightVision]
        val waterVision = context.camera.fog.waterVision
        val factor = when {
            nightVision != null && living === player -> FogCalculator.nightVision(if (nightVision.infinite) -1 else nightVision.remaining.ticks, 1.0f)
            waterVision > 0.0f && player.effects[OtherEffect.ConduitPower] != null -> waterVision
            else -> 0.0f
        }
        val option = profile.light.darknessScale
        val bossFog = session.bossbarManager.bossbars.values.any { it.flags.fog }
        return LightTexture.Inputs(
            skyFactor = LightTexture.skyFactor(environment.current(EnvironmentAttributes.SKY_LIGHT_FACTOR), environment.endFlash.intensity, environment.hideFlash, bossFog),
            skyColor = environment.current(EnvironmentAttributes.SKY_LIGHT_COLOR),
            blockTint = environment.current(EnvironmentAttributes.BLOCK_LIGHT_TINT),
            ambient = environment.current(EnvironmentAttributes.AMBIENT_LIGHT_COLOR),
            nightVisionColor = environment.current(EnvironmentAttributes.NIGHT_VISION_COLOR),
            nightVision = factor,
            bossDarkening = environment.bossDarkening,
            darknessScale = LightTexture.darknessScale(player.age, darkness, option),
            brightness = LightTexture.brightness(profile.light.gamma, darkness, option),
            blockFactor = LightTexture.BLOCK_FACTOR + flicker,
        )
    }

    override fun update(force: Boolean, buffer: LightmapBuffer) {
        if (!clock.ticked) {
            if (force) for (sky in 0 until LightLevel.LEVELS) for (block in 0 until LightLevel.LEVELS) buffer[sky, block] = WHITE
            return
        }
        if (!clock.frame() && !force) return
        val inputs = inputs()
        for (sky in 0 until LightLevel.LEVELS) for (block in 0 until LightLevel.LEVELS) {
            val color = LightTexture.texel(inputs, block, sky)
            buffer[sky, block] = Vec3f(LightTexture.quantize(color[0]) / 255.0f, LightTexture.quantize(color[1]) / 255.0f, LightTexture.quantize(color[2]) / 255.0f)
        }
    }

    private companion object {
        val WHITE = Vec3f(1.0f, 1.0f, 1.0f)
    }
}
