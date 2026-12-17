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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.particle.*
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** `minecraft:block_marker`, rule 110. */
class BlockMarkerParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, state: BlockState) : BillboardParticle(session, x, y, z, null, random) {
    override val layer get() = ParticleLayers.BY_SPRITE

    init {
        gravity = 0.0f
        lifetime = 80
        physics = false
        texture = ParticleWorld.blockSprite(state, blockPosition)
        quadSize = 0.5f
    }
}

/** The terrain piece of rules 112 to 114. */
class TerrainParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, val state: BlockState, position: BlockPosition = ParticleWorld.position(x, y, z)) : BillboardParticle(session, x, y, z, velocity, random) {
    override val layer get() = ParticleLayers.BY_SPRITE

    init {
        texture = ParticleWorld.blockSprite(state, position)
        gravity = 1.0f
        color(0.6f, 0.6f, 0.6f)
        ParticleWorld.tint(state, position)?.let { color(red * it.redf, green * it.greenf, blue * it.bluef) }
        quadSize /= 2.0f
        subTile(random)
    }
}

/** `minecraft:falling_dust`, rule 115. */
class FallingDustParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, red: Float, green: Float, blue: Float) : BillboardParticle(session, x, y, z, null, random) {
    val rotationSpeed: Float

    init {
        color(red, green, blue)
        firstSprite(ParticleSprites.GENERIC)
        quadSize *= 0.67499995f
        lifetime = max(((32.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt() * 0.9f).toInt(), 1)
        rotationSpeed = (random.nextFloat() - 0.5f) * 0.1f
        roll = random.nextFloat() * (2.0f * PI.toFloat())
        previousRoll = roll
    }

    override fun quadSize(partial: Float) = quadSize * growth(partial)

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        spriteFromAge(ParticleSprites.GENERIC)
        previousRoll = roll
        roll += PI.toFloat() * rotationSpeed * 2.0f
        if (onGround) {
            roll = 0.0f
            previousRoll = 0.0f
        }
        move(velocityX, velocityY, velocityZ)
        velocityY = max(velocityY - 0.003, -0.14)
    }
}

/** The item pieces of rules 116 to 119. */
class ItemPieceParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, spawn: Vec3d?) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {
    override val layer get() = ParticleLayers.BY_SPRITE

    init {
        if (spawn != null) setVelocity(velocityX * 0.1 + spawn.x, velocityY * 0.1 + spawn.y, velocityZ * 0.1 + spawn.z)
        gravity = 1.0f
        quadSize /= 2.0f
        subTile(random)
    }
}

/** `minecraft:lava`, rule 120. */
class LavaParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {

    init {
        gravity = 0.75f
        friction = 0.999f
        velocityX *= 0.8
        velocityZ *= 0.8
        velocityY = (random.nextFloat() * 0.4f + 0.05f).toDouble()
        quadSize *= random.nextFloat() * 2.0f + 0.2f
        lifetime = (16.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt()
    }

    override fun light(partial: Float) = ParticleLight.block15(super.light(partial))

    override fun quadSize(partial: Float): Float {
        val s = (age + partial) / lifetime
        return quadSize * (1.0f - s * s)
    }

    override fun tick() {
        super.tick()
        if (removed) return
        if (random.nextFloat() > age.toFloat() / lifetime) insert(SMOKE, x, y, z, velocityX, velocityY, velocityZ)
    }

    private companion object {
        val SMOKE = minecraft("smoke")
    }
}

/** `minecraft:campfire_cosy_smoke` and `minecraft:campfire_signal_smoke`, rule 121. */
class CampfireSmokeParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random, signal: Boolean) : BillboardParticle(session, x, y, z, null, random) {
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        quadSize *= 3.0f
        scale(3.0f)
        setSize(0.25f, 0.25f)
        lifetime = random.nextInt(50) + if (signal) 280 else 80
        gravity = 3.0E-6f
        setVelocity(velocityX, velocityY + random.nextFloat() / 500.0f, velocityZ)
    }

    override fun tick() {
        savePrevious()
        if (age >= lifetime || alpha <= 0.0f) return remove()
        age++
        velocityX += random.nextFloat() / 5000.0f * (if (random.nextBoolean()) 1 else -1)
        velocityZ += random.nextFloat() / 5000.0f * (if (random.nextBoolean()) 1 else -1)
        velocityY -= gravity
        move(velocityX, velocityY, velocityZ)
        if (age >= lifetime - 60 && alpha > 0.01f) alpha -= 0.015f
    }
}

/** `minecraft:cloud` and `minecraft:sneeze`, rules 122 and 123. */
class CloudParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : BillboardParticle(session, x, y, z, Vec3d.EMPTY, random) {
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        friction = 0.96f
        setVelocity(velocityX * 0.1 + velocity.x, velocityY * 0.1 + velocity.y, velocityZ * 0.1 + velocity.z)
        val gray = 1.0f - random.nextFloat() * 0.3f
        color(gray, gray, gray)
        quadSize *= 1.875f
        lifetime = max(((8.0f / (random.nextFloat() * 0.8f + 0.3f)).toInt() * 2.5f).toInt(), 1)
        physics = false
        spriteFromAge(ParticleSprites.GENERIC)
    }

    override fun quadSize(partial: Float) = quadSize * growth(partial)

    override fun tick() {
        super.tick()
        if (removed) return
        spriteFromAge(ParticleSprites.GENERIC)
        val player = nearestPlayer() ?: return
        val position = player.physics.position
        if (y <= position.y) return
        y += (position.y - y) * 0.2
        velocityY += (player.physics.velocity.y - velocityY) * 0.2
        setPosition(x, y, z)
    }

    private fun nearestPlayer(): PlayerEntity? {
        var nearest: PlayerEntity? = null
        var distance = 4.0
        for (entity in session.world.entities) {
            if (entity !is PlayerEntity || entity.gamemode == Gamemodes.SPECTATOR) continue
            val position = entity.physics.position
            val dx = x - position.x
            val dy = y - position.y
            val dz = z - position.z
            val squared = dx * dx + dy * dy + dz * dz
            if (squared >= distance) continue
            distance = squared
            nearest = entity
        }
        return nearest
    }
}

/** `minecraft:elder_guardian`, rule 126: simulated in its own group; the model drawing belongs to entity rendering. */
class ElderGuardianParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random) : Particle(session, x, y, z, null, random) {
    override val group get() = ParticleGroups.ELDER_GUARDIAN

    init {
        lifetime = 30
        gravity = 0.0f
    }

    /** The animation fraction a = (age + partial) ÷ lifetime at the render partial tick. */
    fun progress(partial: Float) = (age + partial) / lifetime

    companion object {
        const val SCALE = 0.42553192f

        fun alpha(progress: Float) = 0.05f + 0.5f * ParticleMath.sin(PI.toFloat() * progress)

        /** The camera-space pose of rule 126 placed in the world through the inverse of the rigid [view] matrix. */
        fun matrix(view: Mat4f, progress: Float): MMat4f {
            val matrix = MMat4f(1.0f)
            for (row in 0 until 3) {
                for (column in 0 until 3) matrix[row, column] = view[column, row]
                matrix[row, 3] = -(view[0, row] * view[0, 3] + view[1, row] * view[1, 3] + view[2, row] * view[2, 3])
            }
            matrix.rotateXAssign((60.0f - 150.0f * progress).rad)
            matrix.scaleAssign(SCALE, -SCALE, -SCALE)
            matrix.translateAssign(0.0f, -0.56f, 3.5f)
            return matrix
        }
    }
}

/** Item-pickup animation of rule 145. */
/** [item] is the flying copy; [source] is the original, which carries the fire flag and the labels. */
class ItemPickupParticle(session: PlaySession, val item: Entity, val target: Entity, random: Random = ParticleRandom(), source: Entity = item) :
    Particle(session, item.physics.position.x, item.physics.position.y, item.physics.position.z, null, random) {
    override val group get() = ParticleGroups.ITEM_PICKUP
    val startX = x; val startY = y; val startZ = z
    var targetX = 0.0; var targetY = 0.0; var targetZ = 0.0
    var previousTargetX = 0.0; var previousTargetY = 0.0; var previousTargetZ = 0.0
    var life = 0

    /** rendering/entity-flames 4.2: the fire flag, extracted once when the animation starts. */
    val burning = EntityLight.flame(source)

    /** The invisible flag, extracted once when the animation starts. */
    val invisible = source.isInvisible

    /** rendering/entity-light-shadows A13.1: the light extracted once, with partial tick 1, when the animation starts. */
    val light = EntityLight.light(source, 1.0f, session.world::getLight)

    /** Both lines the original shows when the animation starts, with its discrete flag. */
    val name = source.renderer?.name?.takeIf { it.isVisible() }?.text
    val score = source.renderer?.score?.takeIf { it.isVisible() }?.text
    val discrete = source.renderer?.name?.discrete ?: source.isSneaking

    init {
        updateTarget()
        saveTarget()
    }

    private fun saveTarget() {
        previousTargetX = targetX; previousTargetY = targetY; previousTargetZ = targetZ
    }

    private fun updateTarget() {
        val pos = target.physics.position
        targetX = pos.x
        targetY = pos.y + target.eyeHeight * 0.5
        targetZ = pos.z
    }

    fun interpolatedPosition(partial: Float): Vec3d {
        val f = (life + partial) / 3.0f
        val time = (f * f).toDouble()
        val tx = previousTargetX + (targetX - previousTargetX) * partial
        val ty = previousTargetY + (targetY - previousTargetY) * partial
        val tz = previousTargetZ + (targetZ - previousTargetZ) * partial
        return Vec3d(startX + (tx - startX) * time, startY + (ty - startY) * time, startZ + (tz - startZ) * time)
    }

    override fun tick() {
        saveTarget()
        updateTarget()
        if (++life == 3) remove()
    }
}

/** The spell family of rule 127. */
class SpellParticle(session: PlaySession, x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double, random: Random, val frames: ParticleSprites) :
    BillboardParticle(session, x, y, z, Vec3d(0.5 - SOURCE.nextDouble(), velocityY, 0.5 - SOURCE.nextDouble()), random) {
    var originalAlpha = 1.0f
        private set
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        friction = 0.96f
        gravity = -0.1f
        speedUp = true
        this.velocityY *= 0.2
        if (velocityX == 0.0 && velocityZ == 0.0) {
            this.velocityX *= 0.1
            this.velocityZ *= 0.1
        }
        quadSize *= 0.75f
        lifetime = (8.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt()
        physics = false
        spriteFromAge(frames)
        if (scoped()) storeAlpha(0.0f)
    }

    fun storeAlpha(alpha: Float) {
        this.alpha = alpha
        originalAlpha = alpha
    }

    private fun scoped(): Boolean {
        val eye = ParticleWorld.scoping(session) ?: return false
        val dx = x - eye.x
        val dy = y - eye.y
        val dz = z - eye.z
        return dx * dx + dy * dy + dz * dz <= 9.0
    }

    override fun tick() {
        super.tick()
        spriteFromAge(frames)
        alpha = if (scoped()) 0.0f else alpha + (originalAlpha - alpha) * 0.05f
    }

    companion object {
        /** The client-wide shared spell source. */
        val SOURCE: Random = ParticleRandom()
    }
}

/** `minecraft:current_down`, rule 128. */
class CurrentDownParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, val radius: Float) : BillboardParticle(session, x, y, z, null, random) {
    var angle = 0.0f

    init {
        lifetime = (random.nextFloat() * 60.0f).toInt() + 30
        physics = false
        setVelocity(0.0, -0.05, 0.0)
        setSize(0.02f, 0.02f)
        quadSize *= random.nextFloat() * 0.6f + 0.2f
        gravity = 0.002f
    }

    override fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        velocityX += radius * ParticleMath.cos(angle)
        velocityZ += radius * ParticleMath.sin(angle)
        velocityX *= 0.07
        velocityZ *= 0.07
        move(velocityX, velocityY, velocityZ)
        if (!ParticleWorld.isWater(ParticleWorld.fluid(session, blockPosition)) || onGround) remove()
        angle += 0.08f
    }
}

/** `minecraft:firefly`, rule 129. */
class FireflyParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : BillboardParticle(session, x, y, z, velocity, random) {
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        friction = 0.96f
        speedUp = true
        quadSize *= 0.75f
        setVelocity(velocityX * 0.8, velocityY * 0.8, velocityZ * 0.8)
        quadSize *= 1.5f
        scale(1.5f)
        alpha = 0.0f
    }

    override fun light(partial: Float) = (255.0f * fade(((age + partial) / lifetime).coerceIn(0.0f, 1.0f), 0.1f, 0.3f)).toInt()

    override fun tick() {
        super.tick()
        if (removed) return
        if (!ParticleWorld.isAir(ParticleWorld.state(session, blockPosition))) return remove()
        alpha = fade((age.toFloat() / lifetime).coerceIn(0.0f, 1.0f), 0.3f, 0.5f)
        if (random.nextFloat() > 0.95f || age == 1) setVelocity(-0.05 + 0.1 * random.nextFloat(), -0.05 + 0.1 * random.nextFloat(), -0.05 + 0.1 * random.nextFloat())
    }

    companion object {
        fun fade(progress: Float, fadeIn: Float, fadeOut: Float) = when {
            progress >= 1.0f - fadeIn -> (1.0f - progress) / fadeIn
            progress <= fadeOut -> progress / fadeOut
            else -> 1.0f
        }
    }
}

/** `minecraft:geyser_plume`, rule 130. */
class GeyserPlumeParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, water: Int) : BillboardParticle(session, x, y, z, velocity, random) {
    val startY = y
    val topY: Double
    val sprayX: Float
    val sprayZ: Float
    val propulsion: Float
    val minSize: Float
    val maxSize: Float
    var done = false

    init {
        val h = 5 * max(1, water)
        lifetime = 5 * h
        speedUp = true
        velocityY = 0.0
        topY = startY + h - 1
        sprayX = (session.world.random.nextFloat() - 0.5f) * 0.2f
        sprayZ = (session.world.random.nextFloat() - 0.5f) * 0.2f
        friction = 1.0f
        propulsion = (if (water == 1) 1.5f else 1.0f) * h * 1.45f
        gravity = -propulsion
        val base = quadSize * 0.75f
        minSize = base * (2.0f + h / 8.0f)
        maxSize = base * (3.0f + h / 8.0f)
        quadSize = minSize
        spriteFromAge(ParticleSprites.GEYSER_PLUME)
    }

    override fun tick() {
        super.tick()
        if (removed) return
        update()
    }

    /** The work after the base tick. */
    fun update() {
        if (!done && (velocityY < 0.0 || y > topY || y == previousY)) {
            lifetime = min(lifetime, age + 5)
            friction = 0.0f
            done = true
        }
        val progress = ((y - startY) / (topY - startY)).coerceIn(0.0, 1.0).toFloat()
        gravity = propulsion * (progress * progress * progress) * 0.12f
        velocityX = (progress * sprayX).toDouble()
        velocityZ = (progress * sprayZ).toDouble()
        spriteFromAge(ParticleSprites.GEYSER_PLUME)
        quadSize = minSize + progress * (maxSize - minSize)
    }
}

/** A no-render particle whose base tick still runs the rest of its tick on the removing tick, rules 131 and 132. */
abstract class NoRenderParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random) : Particle(session, x, y, z, null, random) {
    override val group get() = ParticleGroups.NO_RENDER

    protected fun baseTick() {
        savePrevious()
        if (age++ >= lifetime) remove()
    }
}

/** `minecraft:geyser`, rule 131. */
class GeyserParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, val water: Int, val spawn: Vec3d) : NoRenderParticle(session, x, y, z, random) {

    init {
        lifetime = 20
    }

    override fun tick() {
        baseTick()
        if (age % 2 == 0) emit(BASE, 2, 1.5f)
        emit(PLUME, water + 2, null)
        if (age % 10 == 0) emit(POOF, 20, 2.0f)
    }

    private fun emit(type: org.libreblock.data.registries.identified.ResourceLocation, count: Int, burst: Float?) {
        val values = if (burst == null) mapOf("water_blocks" to water) else mapOf("water_blocks" to water, "burst_impulse_base" to burst)
        for (i in 0 until count) insert(type, x, y, z, spawn.x, spawn.y, spawn.z) { CodecParticleData(it, values) }
    }

    private companion object {
        val BASE = minecraft("geyser_base")
        val PLUME = minecraft("geyser_plume")
        val POOF = minecraft("geyser_poof")
    }
}

/** `minecraft:noxious_gas_cloud`, rule 132. */
class NoxiousGasCloudParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random) : NoRenderParticle(session, x, y, z, random) {

    init {
        lifetime = 20
    }

    override fun tick() {
        baseTick()
        if (age % 2 != 0) return
        val source = blockPosition
        val random = session.world.random
        val dx = random.nextFloat() - 0.5
        val dz = random.nextFloat() - 0.5
        val distance = 3.0 * random.nextFloat()
        val length = sqrt(dx * dx + dz * dz)
        val scale = if (length < 1.0E-4) 0.0 else distance / length
        val pointX = source.x + 0.5 + dx * scale
        val pointY = source.y + 0.5 - 0.25
        val pointZ = source.z + 0.5 + dz * scale
        if (reachable(source, pointX, pointY, pointZ)) insert(NOXIOUS_GAS, pointX, pointY, pointZ, alwaysVisible = true)
    }

    fun reachable(source: BlockPosition, x: Double, y: Double, z: Double): Boolean {
        val block = ParticleWorld.position(x, y, z)
        val state = ParticleWorld.state(session, block)
        val context = ShapeContext(entityBottom = block.y - 1.0, entityContext = true)
        val passable = ParticleWorld.isAir(state) || ParticleWorld.isWater(ParticleWorld.fluid(state)) || ParticleWorld.collision(state, block, context).isEmpty()
        if (!passable) return false
        val cx = x - (source.x + 0.5)
        val cy = y - (source.y + 0.5)
        val cz = z - (source.z + 0.5)
        if (cx * cx + cy * cy + cz * cz > 9.0) return false
        val fluid = ParticleWorld.fluid(session, ParticleWorld.position(x, y - 1.0, z))
        if (!ParticleWorld.isWater(fluid) || !fluid.source) return false
        return !ParticleWorld.hitsBlock(session, source.x + 0.5, source.y - 0.5, source.z + 0.5, x, y - 1.0, z)
    }

    private companion object {
        val NOXIOUS_GAS = minecraft("noxious_gas")
    }
}

/** `minecraft:gust_emitter_large` and `minecraft:gust_emitter_small`, rule 133. */
class GustEmitterParticle(session: PlaySession, x: Double, y: Double, z: Double, random: Random, val scale: Double, lifetime: Int, val delay: Int) : Particle(session, x, y, z, null, random) {
    override val group get() = ParticleGroups.NO_RENDER

    init {
        this.lifetime = lifetime
    }

    override fun tick() {
        if (age % (delay + 1) == 0) {
            for (i in 0 until 3) {
                val offsetX = (random.nextDouble() - random.nextDouble()) * scale
                val offsetY = (random.nextDouble() - random.nextDouble()) * scale
                val offsetZ = (random.nextDouble() - random.nextDouble()) * scale
                insert(GUST, x + offsetX, y + offsetY, z + offsetZ, age.toDouble() / lifetime)
            }
        }
        if (age++ == lifetime) remove()
    }

    private companion object {
        val GUST = minecraft("gust")
    }
}

/** The animated billboard family of rule 134. */
open class AnimatedParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, val frames: ParticleSprites, val fade: Int? = null) : BillboardParticle(session, x, y, z, null, random) {
    override val layer get() = ParticleLayers.TRANSLUCENT

    init {
        firstSprite(frames)
        setVelocity(velocity.x, velocity.y, velocity.z)
    }

    override fun light(partial: Float) = ParticleLight.FULL_BRIGHT

    override fun tick() {
        super.tick()
        spriteFromAge(frames)
        val half = lifetime / 2
        if (age <= half) return
        alpha = 1.0f - (age - half).toFloat() / lifetime
        val fade = fade ?: return
        red += (((fade shr 16) and 0xFF) / 255.0f - red) * 0.2f
        green += (((fade shr 8) and 0xFF) / 255.0f - green) * 0.2f
        blue += ((fade and 0xFF) / 255.0f - blue) * 0.2f
    }
}

class EndRodParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : AnimatedParticle(session, x, y, z, velocity, random, ParticleSprites.GLITTER, 15916745) {
    init {
        gravity = 0.0125f
        friction = 0.91f
        quadSize *= 0.75f
        lifetime = 60 + random.nextInt(12)
    }

    override fun move(x: Double, y: Double, z: Double) = moveBox(x, y, z)
}

class TotemParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random) : AnimatedParticle(session, x, y, z, velocity, random, ParticleSprites.GLITTER) {
    init {
        gravity = 1.25f
        friction = 0.6f
        quadSize *= 0.75f
        lifetime = 60 + random.nextInt(12)
        if (random.nextInt(4) == 0) color(0.6f + random.nextFloat() * 0.2f, 0.6f + random.nextFloat() * 0.3f, random.nextFloat() * 0.2f)
        else color(0.1f + random.nextFloat() * 0.2f, 0.4f + random.nextFloat() * 0.3f, random.nextFloat() * 0.2f)
    }
}

class SquidInkParticle(session: PlaySession, x: Double, y: Double, z: Double, velocity: Vec3d, random: Random, glowing: Boolean) : AnimatedParticle(session, x, y, z, velocity, random, ParticleSprites.GENERIC) {
    init {
        friction = 0.92f
        gravity = 0.0f
        quadSize = 0.5f
        alpha = 1.0f
        physics = false
        lifetime = (6.0f / (random.nextFloat() * 0.8f + 0.2f)).toInt()
        if (glowing) color(0.2f, 0.8f, 0.6f) else color(0.0f, 0.0f, 0.0f)
    }

    override fun tick() {
        super.tick()
        if (!removed && ParticleWorld.isAir(ParticleWorld.state(session, blockPosition))) velocityY -= 0.0074
    }
}

object OtherParticles {

    private fun state(spawn: ParticleSpawn) = (spawn.data as? BlockParticleData)?.blockState

    private fun terrain(spawn: ParticleSpawn): TerrainParticle? {
        val state = state(spawn) ?: return null
        if (ParticleWorld.isAir(state) || state.block.identifier == MinecraftBlocks.MOVING_PISTON || state.block.identifier in LevelEventHandler.NO_TERRAIN) return null
        return TerrainParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocity, spawn.own, state)
    }

    private fun fallingDust(spawn: ParticleSpawn): FallingDustParticle? {
        val state = state(spawn)
        if (state != null && !ParticleWorld.isAir(state) && state.block.identifier in LevelEventHandler.INVISIBLE_RENDER) return null
        var red = 0.0f
        var green = 0.0f
        var blue = 0.0f
        if (state != null && !ParticleWorld.isAir(state)) {
            val color = ParticleWorld.dustColor(state, ParticleWorld.position(spawn.x, spawn.y, spawn.z))
            red = (color shr 16 and 0xFF) / 255.0f; green = (color shr 8 and 0xFF) / 255.0f; blue = (color and 0xFF) / 255.0f
        }
        return FallingDustParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.own, red, green, blue)
    }

    private fun item(spawn: ParticleSpawn, item: String?, input: Vec3d?) = ItemPieceParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.own, input).apply {
        if (item == null) firstSprite(ParticleSprites.SULFUR_CUBE_GOO)
        else texture = ParticleWorld.itemSprite(session, session.registries.item[minecraft(item)], null, spawn.engine)
    }

    private fun spell(spawn: ParticleSpawn, sprites: ParticleSprites) = SpellParticle(spawn.session, spawn.x, spawn.y, spawn.z, spawn.velocityX, spawn.velocityY, spawn.velocityZ, spawn.own, sprites)

    private fun firefly(spawn: ParticleSpawn): FireflyParticle {
        val x = 0.5 - spawn.engine.nextDouble()
        val y = if (spawn.engine.nextBoolean()) spawn.velocityY else -spawn.velocityY
        val z = 0.5 - spawn.engine.nextDouble()
        val sprite = spawn.engine.nextInt(ParticleSprites.FIREFLY.names.size)
        return FireflyParticle(spawn.session, spawn.x, spawn.y, spawn.z, Vec3d(x, y, z), spawn.own).apply {
            sprites = ParticleSprites.FIREFLY
            spriteIndex = sprite
            lifetime = 200 + spawn.engine.nextInt(101)
        }
    }

    private fun plume(spawn: ParticleSpawn): GeyserPlumeParticle {
        val x = spawn.x + (spawn.engine.nextFloat() - 0.5f) * 0.2f
        val y = spawn.y + spawn.engine.nextFloat()
        val z = spawn.z + (spawn.engine.nextFloat() - 0.5f) * 0.2f
        return GeyserPlumeParticle(spawn.session, x, y, z, spawn.velocity, spawn.own, spawn.int("water_blocks"))
    }

    val PROVIDERS: Map<String, ParticleProvider> = mapOf(
        "block_marker" to { state(it)?.let { state -> BlockMarkerParticle(it.session, it.x, it.y, it.z, it.own, state) } },
        "block" to { terrain(it) },
        "block_crumble" to { terrain(it)?.apply { setVelocity(0.0, 0.0, 0.0); lifetime = 1 + it.engine.nextInt(10) } },
        "dust_pillar" to { terrain(it)?.apply { setVelocity(it.engine.nextGaussian() / 30.0, it.velocityY + it.engine.nextGaussian() / 2.0, it.engine.nextGaussian() / 30.0); lifetime = 20 + it.engine.nextInt(20) } },
        "falling_dust" to { fallingDust(it) },
        "item" to { ItemPieceParticle(it.session, it.x, it.y, it.z, it.own, it.velocity).apply { texture = (it.data as? ItemParticleData).let { data -> ParticleWorld.itemSprite(session, data?.template?.let { template -> session.registries.item[template.item] }, data?.stack, it.engine) } } },
        "item_slime" to { item(it, "slime_ball", null) },
        "item_cobweb" to { item(it, "cobweb", null) },
        "sulfur_cube_goo" to { item(it, null, null) },
        "lava" to { LavaParticle(it.session, it.x, it.y, it.z, it.own).apply { pickSprite(ParticleSprites.LAVA, it.engine) } },
        "campfire_cosy_smoke" to { CampfireSmokeParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own, false).apply { alpha = 0.9f; pickSprite(ParticleSprites.BIG_SMOKE, it.engine) } },
        "campfire_signal_smoke" to { CampfireSmokeParticle(it.session, it.x, it.y, it.z, it.velocityX, it.velocityY, it.velocityZ, it.own, true).apply { alpha = 0.95f; pickSprite(ParticleSprites.BIG_SMOKE, it.engine) } },
        "cloud" to { CloudParticle(it.session, it.x, it.y, it.z, it.velocity, it.own) },
        "sneeze" to { CloudParticle(it.session, it.x, it.y, it.z, it.velocity, it.own).apply { color(0.22f, 1.0f, 0.53f); alpha = 0.4f } },
        "elder_guardian" to { ElderGuardianParticle(it.session, it.x, it.y, it.z, it.own) },
        "effect" to { spell(it, ParticleSprites.EFFECT).apply { color(it.int("color")); power(it.float("power")) } },
        "instant_effect" to { spell(it, ParticleSprites.SPELL).apply { color(it.int("color")); power(it.float("power")) } },
        "entity_effect" to { spell(it, ParticleSprites.EFFECT).apply { color(it.int("color")); storeAlpha(((it.int("color") ushr 24) and 0xFF) / 255.0f) } },
        "infested" to { spell(it, ParticleSprites.INFESTED) },
        "raid_omen" to { spell(it, ParticleSprites.RAID_OMEN) },
        "trial_omen" to { spell(it, ParticleSprites.TRIAL_OMEN) },
        "witch" to { spell(it, ParticleSprites.SPELL).apply { val brightness = it.engine.nextFloat() * 0.5f + 0.35f; color(brightness, 0.0f, brightness) } },
        "current_down" to { CurrentDownParticle(it.session, it.x, it.y, it.z, it.own, it.float("radius")).apply { pickSprite(ParticleSprites.BUBBLE, it.engine) } },
        "firefly" to { firefly(it) },
        "geyser_plume" to { plume(it) },
        "geyser" to { GeyserParticle(it.session, it.x, it.y, it.z, it.own, it.int("water_blocks"), it.velocity) },
        "noxious_gas_cloud" to { NoxiousGasCloudParticle(it.session, it.x, it.y, it.z, it.own) },
        "gust_emitter_large" to { GustEmitterParticle(it.session, it.x, it.y, it.z, it.own, 3.0, 7, 0) },
        "gust_emitter_small" to { GustEmitterParticle(it.session, it.x, it.y, it.z, it.own, 1.0, 3, 2) },
        "end_rod" to { EndRodParticle(it.session, it.x, it.y, it.z, it.velocity, it.own) },
        "totem_of_undying" to { TotemParticle(it.session, it.x, it.y, it.z, it.velocity, it.own) },
        "squid_ink" to { SquidInkParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, false) },
        "glow_squid_ink" to { SquidInkParticle(it.session, it.x, it.y, it.z, it.velocity, it.own, true) },
    )
}
