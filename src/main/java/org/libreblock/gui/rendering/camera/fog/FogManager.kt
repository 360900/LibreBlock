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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.blocks.types.pixlyzer.snow.PowderSnowBlock
import org.libreblock.data.registries.effects.damage.DamageEffect
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.SkyBox
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.AbstractShader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.sky.SkyGeometry
import org.libreblock.protocol.network.session.play.tick.TickUtil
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
    private var lastFrame = now()
    private var waterVisionTime = 0
    private var registered = false

    /** Water vision amount of the local player: zero unless the eye is in water (rule 37). */
    val waterVision get() = if (session.player.physics.submersion.eye is WaterFluid) FogCalculator.waterVision(waterVisionTime) else 0.0f

    private fun tick() {
        val player = session.player
        waterVisionTime = FogCalculator.tickWaterVision(waterVisionTime, player.physics.submersion.eye is WaterFluid, player.gamemode == Gamemodes.SPECTATOR)
    }

    private fun fluid(fluid: Fluid, position: BlockPosition): FogCalculator.Fluid? {
        val state = session.world[position] ?: return null
        if (!fluid.matches(state)) return null
        val type = if (fluid is WaterFluid) FogType.WATER else if (fluid is LavaFluid) FogType.LAVA else return null
        var surface = fluid.getHeight(state).toDouble()
        if (surface >= Fluid.MAX_LEVEL) {
            val above = session.world[position + BlockPosition(0, 1, 0)]
            if (above != null && BlockStateFlags.FULL_COLLISION in above.flags) surface = 1.0
        }
        return FogCalculator.Fluid(type, surface, fluid is WaterFluid)
    }

    private fun fluid(x: Int, y: Int, z: Int): FogCalculator.Fluid? {
        val position = BlockPosition(x, y, z)
        val holder = session.world[position]?.block as? FluidHolder ?: return null
        return fluid(holder.fluid, position)
    }

    private fun type(camera: Vec3d): FogType {
        val view = context.camera.view.view
        val forward = Vec3d(view.front)
        val length = sqrt(forward.x * forward.x + forward.z * forward.z)
        val right = if (length == 0.0) Vec3d(1.0, 0.0, 0.0) else Vec3d(-forward.z / length, 0.0, forward.x / length)
        val up = Vec3d(right.y * forward.z - right.z * forward.y, right.z * forward.x - right.x * forward.z, right.x * forward.y - right.y * forward.x)
        val window = context.window.size
        val (height, width) = FogCalculator.nearPlane(profile.camera.fov, window.x, maxOf(window.y, 1))
        return FogCalculator.type(camera, forward, up, right * -1.0, height, width, ::fluid) { x, y, z -> session.world[BlockPosition(x, y, z)]?.block is PowderSnowBlock }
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
        val now = now()
        val ticks = ((now - lastFrame) / TickUtil.TIME_PER_TICK).toFloat()
        lastFrame = now
        val position = BlockPosition(floor(camera.x).toInt(), floor(camera.y).toInt(), floor(camera.z).toInt())
        rainFog = FogCalculator.rainFog(rainFog, weather.rain, session.world.getLight(position).sky, session.world.biomes[position]?.hasPrecipitation == true, ticks)
        fun <T : Any> get(attribute: org.libreblock.data.world.environment.EnvironmentAttribute<T>) = environment[attribute, partial]
        return FogInput(
            type = type,
            renderChunks = session.world.view.viewDistance,
            spectator = (entity as? PlayerEntity)?.gamemode == Gamemodes.SPECTATOR,
            fireResistance = living?.effects?.get(DamageEffect.FireResistance) != null,
            localPlayer = local,
            blindness = blindness?.let { if (it.infinite) -1 else it.remaining.ticks },
            darkness = darkness?.let { 1.0f },
            nightVision = if (nightVision != null && darkness == null) FogCalculator.nightVision(if (nightVision.infinite) -1 else nightVision.remaining.ticks, partial) else 0.0f,
            waterVision = if (local) waterVision else 1.0f,
            fogColor = get(EnvironmentAttributes.FOG_COLOR),
            fogStart = get(EnvironmentAttributes.FOG_START),
            fogEnd = get(EnvironmentAttributes.FOG_END),
            skyFogEnd = get(EnvironmentAttributes.SKY_FOG_END),
            cloudFogEnd = get(EnvironmentAttributes.CLOUD_FOG_END),
            cloudRangeChunks = profile.sky.clouds.range,
            waterFogColor = get(EnvironmentAttributes.WATER_FOG_COLOR),
            waterStart = get(EnvironmentAttributes.WATER_FOG_START),
            waterEnd = get(EnvironmentAttributes.WATER_FOG_END),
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
        if (!registered) {
            session.ticker += Runnable { tick() }
            registered = true
        }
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

    private fun AbstractShader.update() {
        use()
        val native = native
        val skybox = session.world.dimension.environment.skybox
        val overworld = !state.skipSky && skybox == SkyBox.OVERWORLD
        val partial = environment.partial
        native["uFogStart"] = state.start
        native["uFogEnd"] = state.end
        native["uFogRenderStart"] = state.renderStart
        native["uFogRenderEnd"] = state.renderEnd
        native["uFogColor"] = Vec4f(state.color.r, state.color.g, state.color.b, 1.0f)
        var flags = if (state.enabled) FLAG_ENABLE else 0
        if (profile.fog.improved) flags = flags or FLAG_IMPROVED
        if (overworld) flags = flags or FLAG_DOME
        if (overworld && environment[EnvironmentAttributes.HAS_SKY_OCCLUDER, partial]) flags = flags or FLAG_OCCLUDER
        native.setUInt("uFogFlags", flags)
        if (this !is FogShader || !terrainFog) return
        val sky = environment[EnvironmentAttributes.SKY_COLOR, partial]
        native["uFogSkyColor"] = Vec4f(sky.r, sky.g, sky.b, 1.0f)
        native["uFogSkyEnd"] = state.skyEnd
        native["uFogOccluder"] = SkyGeometry.occluder(session.player.renderInfo.eyePosition.y < session.world.dimension.minY, state.type == FogType.WATER).let { Vec2f(it.x, it.y) }
    }

    private companion object {
        const val FLAG_ENABLE = 0x01
        const val FLAG_IMPROVED = 0x02
        const val FLAG_DOME = 0x04
        const val FLAG_OCCLUDER = 0x08
    }
}
