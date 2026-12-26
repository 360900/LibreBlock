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

package org.libreblock.data.world.environment

import org.libreblock.data.world.audio.EndFlashSound
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.protocol.ProtocolStates

/** Boss world darkening amount and its previous tick value (rule 66). */
class BossDarkening {
    var amount = 0.0f
        private set
    var previous = 0.0f
        private set

    fun tick(runsNormally: Boolean, darken: Boolean) {
        if (!runsNormally) return
        previous = amount
        if (darken) amount = minOf(amount + 0.05f, 1.0f) else if (amount > 0.0f) amount -= 0.0125f
    }

    fun at(partial: Float) = previous + partial * (amount - previous)
}

/** The client's environment attributes at the camera, ticked with the client (rendering/sky, rules 2, 6 and 58). */
class WorldEnvironment(private val world: World) {
    /** Camera position recorded at each client tick; the renderer replaces it with the main camera. */
    var camera: () -> Vec3d? = { world.session.camera.entity?.renderInfo?.eyePosition }
    var winScreen: () -> Boolean = { false }
    private var position: Vec3d? = null
    private var sampledSources: List<Pair<AttributeMap, Double>>? = null
    private var supplied: Set<EnvironmentAttribute<*>> = emptySet()
    private var suppliedSize = -1
    val sampler = EnvironmentSampler { Environment.evaluate(it, input(), position, spatial = true, cachedSources = sampledSources) }

    /** Sky flash counter set by lightning bolts (rule 56). */
    @Volatile
    var flash = 0
    val hideFlash get() = world.session.profiles.rendering.sky.hideLightningFlash
    @Volatile
    var suppressEndFlashAudio = false
    var skyDarkening = 0
        private set
    var endFlash = EndFlash()
        private set
    var splashes = RainSplashes(world)
        private set

    var boss = BossDarkening()
        private set
    val bossDarkening get() = boss.amount

    val partial: Float get() = world.session.ticker.timer.world()

    private fun supplied(): Set<EnvironmentAttribute<*>> {
        if ((world.session.connection as? NetworkConnection)?.state == ProtocolStates.CONFIGURATION) return supplied // frames go on while the registry is replaced
        val registry = world.session.registries.biome
        if (registry.size != suppliedSize) {
            suppliedSize = registry.size
            supplied = registry.flatMapTo(HashSet()) { it.attributes.keys }
        }
        return supplied
    }

    /** The layers switched off with the attribute list, until the level is replaced. */
    @Volatile
    private var disabled: Map<EnvironmentAttribute<*>, Set<Int>> = emptyMap()

    fun layers(attribute: EnvironmentAttribute<*>) = Environment.layers(attribute, input())

    fun isLayerEnabled(attribute: EnvironmentAttribute<*>, index: Int) = disabled[attribute]?.contains(index) != true

    internal fun setLayer(attribute: EnvironmentAttribute<*>, index: Int, enabled: Boolean) {
        val layers = disabled[attribute] ?: emptySet()
        val next = if (enabled) layers - index else layers + index
        disabled = if (next.isEmpty()) disabled - attribute else disabled + (attribute to next)
    }

    fun input(): EnvironmentInput {
        val dimension = world.dimension
        val weather = world.weather
        return EnvironmentInput(
            dimension = dimension.environment,
            dimensionKey = world.name,
            hasSkyLight = dimension.skyLight,
            biomes = { x, y, z -> world.biomes.lookup(BlockPosition(x, y.coerceIn(dimension.minY, dimension.maxY), z))?.attributes },
            supplied = supplied(),
            clock = world.time.clock,
            rain = weather.rain,
            thunder = weather.thunderLevel,
            flash = flash > 0 && !hideFlash,
            clocks = { id -> world.session.clocks.total(id) },
            disabled = disabled,
        )
    }

    fun <T : Any> evaluate(attribute: EnvironmentAttribute<T>, position: Vec3d? = this.position) = Environment.evaluate(attribute, input(), position, spatial = false)

    fun <T : Any> trace(attribute: EnvironmentAttribute<T>) = Environment.trace(attribute, input(), position, cachedSources = sampledSources)

    fun <T : Any> evaluateAtBlock(attribute: EnvironmentAttribute<T>, position: BlockPosition) =
        Environment.evaluate(attribute, input(), Vec3d(position.x.toDouble(), position.y.toDouble(), position.z.toDouble()))

    operator fun <T : Any> get(attribute: EnvironmentAttribute<T>, partial: Float = this.partial) = sampler[attribute, partial]

    fun <T : Any> current(attribute: EnvironmentAttribute<T>) = sampler.current(attribute)

    fun bossDarkening(partial: Float) = boss.at(partial)

    /** Level replacement: the camera's [sampler] keeps the previous level's samples until the next camera tick drops them, and the darkening by boss bars its value. */
    fun reset() {
        sampler.invalidate()
        sampledSources = null
        supplied = emptySet()
        suppliedSize = -1
        disabled = emptyMap()
        flash = 0
        skyDarkening = 0
        endFlash = EndFlash()
        splashes = RainSplashes(world)
    }

    /** The darkening by boss bars goes on from the session before a transfer. */
    fun follow(previous: WorldEnvironment) {
        boss = previous.boss
    }

    private fun tickBoss() {
        boss.tick(world.runsNormally, world.session.bossbarManager.bossbars.values.any { it.flags.darkSky })
    }

    private fun tickEndFlash() {
        if (world.dimension.environment.skybox != SkyBox.END) return
        if (!endFlash.tick(world.time.clock)) return
        if (suppressEndFlashAudio || position == null || winScreen()) return
        world.audio?.playDelayed(EndFlashSound(endFlash.direction(), world.random) { camera() }, 30)
    }

    private fun tickSplashes() {
        if (!world.runsNormally || (world.particle == null && world.audio == null)) return
        val camera = position ?: return
        val profiles = world.session.profiles
        splashes.tick(camera, world.weather.rain, profiles.rendering.overlay.weather.radius, profiles.particle.status)
    }

    fun updateDarkening() {
        skyDarkening = skyDarkening(evaluate(EnvironmentAttributes.SKY_LIGHT_LEVEL, null))
    }

    fun tick() {
        if (world.runsNormally) {
            world.breaking.tick(world.time.age)
        }
        if (flash > 0) flash--
        if (hideFlash) flash = 0
        position = camera()
        tickBoss()
        tickEndFlash()
        tickSplashes()
        sampler.tick()
        sampledSources = position?.let { pos -> Environment.sampleSources(pos) { x, y, z -> world.biomes.lookup(BlockPosition(x, y, z))?.attributes } }
    }
}
