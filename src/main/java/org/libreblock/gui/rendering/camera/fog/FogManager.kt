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

package org.libreblock.gui.rendering.camera.fog

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.types.pixlyzer.snow.PowderSnowBlock
import org.libreblock.data.registries.effects.damage.DamageEffect
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.FluidStates.fluidKind
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.AbstractShader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.sky.SkyRenderer
import kotlin.math.floor
import kotlin.math.sqrt

/** Resolves the fog of every frame and hands it to the fogged shaders (rendering/sky, rules 28 to 46 and 39a). */
class FogManager(
    private val context: RenderContext,
) {
    private val session = context.requireSession()
    private val environment = session.world.environment
    private val profile = context.environment.profiles.rendering
    val state = FogState()
    private var rainFog = 0.0f

    /** Water vision amount of the local player: zero unless the eye is in water (rule 37). */
    val waterVision get() = session.player.physics().let { FogCalculator.waterVision(it.waterVisionTime, it.eyeInWater) }

    private fun fluid(fluid: Fluid, position: BlockPosition): FogCalculator.Fluid? {
        val state = session.world[position] ?: return null
        if (!fluid.matches(state)) return null
        val type = if (fluid is WaterFluid) FogType.WATER else if (fluid is LavaFluid) FogType.LAVA else return null
        val above = session.world[position + BlockPosition(0, 1, 0)]
        return FogCalculator.Fluid(type, fluid.cameraHeight(state, above).toDouble(), fluid is WaterFluid)
    }

    private fun fluid(x: Int, y: Int, z: Int): FogCalculator.Fluid? {
        val position = BlockPosition(x.clampX(), y.clampY(), z.clampZ())
        val fluids = session.registries.fluid
        val fluid = when (session.world[position].fluidKind) {
            FluidKind.WATER -> fluids.water
            FluidKind.LAVA -> fluids.lava
            FluidKind.NONE, FluidKind.OTHER -> null
        } ?: return null
        return fluid(fluid, position)
    }

    private fun type(camera: Vec3d): FogType {
        val view = context.camera.view.view
        val forward = Vec3d(view.front)
        val length = sqrt(forward.x * forward.x + forward.z * forward.z)
        val right = if (length == 0.0) Vec3d(1.0, 0.0, 0.0) else Vec3d(-forward.z / length, 0.0, forward.x / length)
        val up = Vec3d(right.y * forward.z - right.z * forward.y, right.z * forward.x - right.x * forward.z, right.x * forward.y - right.y * forward.x)
        val window = context.window.size
        val (height, width) = FogCalculator.nearPlane(profile.camera.fov, window.x, maxOf(window.y, 1))
        return FogCalculator.type(camera, forward, up, right * -1.0, height, width, ::fluid) { x, y, z -> session.world[BlockPosition(x.clampX(), y.clampY(), z.clampZ())]?.block is PowderSnowBlock }
    }

    private fun input(partial: Float, type: FogType): FogInput {
        val camera = context.camera.view.view.eyePosition
        val entity = session.camera.entity
        val living = entity as? LivingEntity
        val blindness = living?.effects?.get(VisionEffect.Blindness)
        val darkness = living?.effects?.get(VisionEffect.Darkness)
        val nightVision = living?.effects?.get(VisionEffect.NightVision)
        val weather = session.world.weather
        val local = entity == session.player
        val position = BlockPosition(floor(camera.x).toInt().clampX(), floor(camera.y).toInt().clampY(), floor(camera.z).toInt().clampZ())
        rainFog = FogCalculator.rainFog(rainFog, weather.rain, session.world.getLight(position).sky, session.world.biomes.lookup(position)?.hasPrecipitation == true, session.ticker.timer.delta)
        fun <T : Any> get(attribute: org.libreblock.data.world.environment.EnvironmentAttribute<T>) = environment[attribute, partial]
        return FogInput(
            type = type,
            renderChunks = session.world.view.viewDistance,
            spectator = (entity as? PlayerEntity)?.gamemode == Gamemodes.SPECTATOR,
            fireResistance = living?.effects?.get(DamageEffect.FireResistance) != null,
            localPlayer = local,
            blindness = blindness?.remaining,
            darkness = darkness?.let { living.effectBlend(VisionEffect.Darkness, partial) },
            nightVision = if (nightVision != null && darkness == null) FogCalculator.nightVision(nightVision.remaining, partial) else 0.0f,
            waterVision = if (local) waterVision else 1.0f,
            fogColor = get(EnvironmentAttributes.FOG_COLOR),
            fogStart = get(EnvironmentAttributes.FOG_START),
            fogEnd = get(EnvironmentAttributes.FOG_END),
            skyFogEnd = get(EnvironmentAttributes.SKY_FOG_END),
            cloudFogEnd = get(EnvironmentAttributes.CLOUD_FOG_END),
            cloudRangeChunks = profile.sky.clouds.range,
            waterFogColor = if (type == FogType.WATER) get(EnvironmentAttributes.WATER_FOG_COLOR) else EnvironmentAttributes.WATER_FOG_COLOR.default,
            waterStart = if (type == FogType.WATER) get(EnvironmentAttributes.WATER_FOG_START) else EnvironmentAttributes.WATER_FOG_START.default,
            waterEnd = if (type == FogType.WATER) get(EnvironmentAttributes.WATER_FOG_END) else EnvironmentAttributes.WATER_FOG_END.default,
            skyColor = get(EnvironmentAttributes.SKY_COLOR),
            sunrise = get(EnvironmentAttributes.SUNRISE_SUNSET_COLOR),
            sunAngle = get(EnvironmentAttributes.SUN_ANGLE),
            forward = Vec3d(context.camera.view.view.front),
            rain = weather.rain,
            thunder = weather.thunderLevel,
            rainFog = rainFog,
            cameraY = camera.y,
            minY = session.world.dimension.minY,
            superflat = session.world.flat,
            bossFog = session.bossbarManager.bossbars.values.any { it.flags.fog },
            bossDarkening = environment.bossDarkening(partial),
        )
    }

    fun draw() {
        val partial = environment.partial
        val type = type(context.camera.view.view.eyePosition)
        val result = FogCalculator.calculate(input(partial, type))
        val changed = result.start != state.start || result.end != state.end || result.renderEnd != state.renderEnd
        state.enabled = profile.fog.enabled
        state.type = type
        state.color = result.color
        state.start = result.start
        state.end = result.end
        state.skyEnd = result.skyEnd
        state.cloudEnd = result.cloudEnd
        state.renderStart = result.renderStart
        state.renderEnd = result.renderEnd
        state.skipSky = result.skipSky
        if (changed) {
            state.revision++
            context.camera.matrix.invalidate()
        }
        for (shader in context.system.shader) {
            if (shader !is FogShader || shader.fog != this) continue
            shader.update()
        }
    }

    fun use(shader: AbstractShader) = shader.update()

    /** Draws [shader] without fog until its next [use] or [draw]. */
    fun disable(shader: AbstractShader) {
        shader.use()
        shader.native.setUInt("uFogFlags", 0)
    }

    private fun AbstractShader.update() {
        use()
        val native = native
        native["uFogStart"] = state.uniformStart
        native["uFogEnd"] = state.uniformEnd
        native["uFogRenderStart"] = state.uniformRenderStart
        native["uFogRenderEnd"] = state.uniformRenderEnd
        native["uFogColor"] = state.uniformColor
        var flags = if (state.enabled) FLAG_ENABLE else 0
        if (profile.fog.improved) flags = flags or FLAG_IMPROVED
        native.setUInt("uFogFlags", flags)
        if (this !is FogShader || !terrainFog) return
        context.renderer[SkyRenderer]?.fog(this) ?: native.setUInt("uFogSky", -1)
    }

    private companion object {
        const val FLAG_ENABLE = 0x01
        const val FLAG_IMPROVED = 0x02
    }
}
