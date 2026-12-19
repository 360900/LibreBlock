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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.bit.BitByte.isBitMask
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.primitive.IntUtil.toInt
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.entities.EntityEffects.blockData
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRenderInfo
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.damage.DamageSource
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.Projectile
import org.libreblock.data.entities.entities.properties.EntityAttachment
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.FireImmunity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.particle.ParticleWorld
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.TickUtil
import org.libreblock.protocol.protocol.buffers.play.EntityMovement
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.util.Initializable
import java.util.*
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

abstract class Entity(
    val session: PlaySession,
    val type: EntityType,
    val data: EntityData,
    private var initialPosition: Vec3d,
    private var initialRotation: EntityRotation,
) : Initializable, EntityAttachable {
    private var initialied = false
    private val lock = Lock.lock()
    private var flags: Int by data(FLAGS_DATA, 0x00) { it.toInt() }
    var random: Random = Random()
    open val soundSource: SoundCategories get() = SoundCategories.NEUTRAL
    var _id: Int? = null
    var _uuid: UUID? = null
    open val id: Int?
        get() {
            if (_id != null) return _id
            _id = session.world.entities.getId(this)
            return _id
        }
    open val uuid: UUID?
        get() {
            if (_uuid != null) return _uuid
            _uuid = session.world.entities.getUUID(this)
            return _uuid
        }

    override val attachment = EntityAttachment(this)
    open val primaryPassenger: Entity? = null
    open val controllingPassenger: Entity? get() = primaryPassenger
    open val clientControlled: Boolean get() = primaryPassenger is LocalPlayerEntity
    open val isLocallyAuthoritative: Boolean get() = clientControlled || controllingPassenger?.isLocallyAuthoritative == true

    /** Whether a vehicle of this type takes passengers at all (entity/interpolation-tracking 19c). */
    open val acceptsPassengers: Boolean get() = true

    /** The vehicle a forced mount on [vehicle] ends on (entity/interpolation-tracking 40e). */
    open fun redirectMount(vehicle: Entity) = vehicle

    open fun onMount(vehicle: Entity) = Unit

    open fun onDismount(vehicle: Entity) = Unit

    open fun onPassengerMount(passenger: Entity) = Unit

    /** Client removal hook (entity/interpolation-tracking 11b). */
    open fun onRemove() = Unit

    val isTicking: Boolean get() = session.world.entities.isTicking(this)

    fun carries(passenger: Entity) = passenger.isPassengerOf(this)

    /** Whether the client simulates this entity (entity/client-entities 15). */
    open val isSimulated: Boolean get() = simulatedEverywhere || isLocallyAuthoritative
    open val simulatedEverywhere: Boolean get() = false

    val interpolator: EntityInterpolator? = unsafeNull()

    /** Base the relative move deltas decode against (entity/client-entities 18). */
    var positionBase = initialPosition

    var removed = false
    open val isAlive: Boolean get() = !removed
    var noPhysics = false

    open val canSprint: Boolean get() = false
    open val hasCustomInventory: Boolean get() = false

    open fun isCollidableWith(other: Entity?): Boolean = false

    open val dimensions = Vec2f(type.width, type.height)
    open val defaultAABB: AABB? = null


    protected fun createDefaultAABB(): AABB? {
        val halfWidth = dimensions.x / 2.0f
        if (halfWidth == 0.0f) return null
        return AABB(Vec3d(-halfWidth, 0.0f, -halfWidth), Vec3d(halfWidth, dimensions.y, halfWidth))
    }

    open fun getDimensions(pose: Poses): Vec2f? = dimensions

    /** Rebuilds the bounding box from the current dimensions (entity/interpolation-tracking 32). */
    open fun refreshDimensions() {
        if (!initialied) return
        DEFAULT_AABB[this] = createDefaultAABB()
        physics.forceTeleport(physics.position)
    }

    open val eyeHeight: Float get() = if (type.height == 0.0f) 0.0f else dimensions.y * (type.eyeHeight / type.height)

    val renderInfo: EntityRenderInfo = unsafeNull()

    open var renderer: EntityRenderer<*>? = null

    open val physics: EntityPhysics<*> = unsafeNull()

    open val canRaycast: Boolean get() = true


    var age = 0

    open val name: ChatComponent? get() = customName


    open fun forceTeleport(position: Vec3d) {
        physics.forceTeleport(position)
    }

    open fun forceRotate(rotation: EntityRotation) {
        physics.forceSetRotation(rotation)
    }

    open fun forceMove(delta: Vec3d) {
        if (delta.length2() < 1.0E-7) return

        physics.forceMove(delta)
    }

    fun setHeadRotation(headYaw: Float) {
        physics.forceSetHeadYaw(headYaw)
    }

    /** Head yaw setter; the lerp step and the body control write the head yaw directly (entity/interpolation-tracking 29a). */
    open fun setHeadYaw(headYaw: Float) = setHeadRotation(headYaw)

    /** Head yaw from a rotate head or position sync packet (entity/client-entities 19). */
    open fun lerpHeadTo(headYaw: Float) = setHeadRotation(headYaw)

    open fun createInterpolator(): EntityInterpolator? = null

    /** Single leash offset (entity/client-entities 58). */
    open fun leashOffset(partial: Float): Vec3d = leashOffset(eyeHeight, 0.4f * dimensions.x)
    open val quadLeash: QuadLeash? get() = null
    open val quadHolder: QuadLeash? get() = null

    protected fun leashOffset(y: Float, z: Float) = Vec3d(0.0, y.toDouble(), z.toDouble())

    /** Add entity, after the data and velocity are applied (entity/client-entities 22). */
    open fun onSpawn(headYaw: Float) {
        snap(physics.position, physics.rotation.yaw, physics.rotation.pitch)
        setHeadRotation(headYaw)
    }

    /** Initial velocity of add entity (entity/interpolation-tracking 10c). */
    open fun spawnVelocity(velocity: Vec3d) = setVelocity(velocity)

    open fun canSpawn() = true

    /** Stores a velocity; non-finite vectors are ignored (entity/interpolation-tracking 18c). */
    open fun setVelocity(velocity: Vec3d) {
        if (velocity.x.isFinite() && velocity.y.isFinite() && velocity.z.isFinite()) physics.velocity.put(velocity)
    }

    /** Set entity motion (entity/client-entities 21). */
    open fun setVelocityFromPacket(velocity: Vec3d) = setVelocity(velocity)

    /** Move or interpolate (entity/client-entities 4). */
    fun moveOrInterpolate(path: InterpolationPath?, yaw: Float?, pitch: Float?) {
        interpolator?.let { return it.moveTo(path, yaw, pitch) }
        if (path != null) physics.forceTeleport(path.end)
        if (yaw != null && pitch != null) physics.setRotation(yaw, pitch)
    }

    /** Sets position and rotation together with their old values; [keepTickOldPosition] leaves the tick-start position alone. */
    open fun snap(position: Vec3d, yaw: Float, pitch: Float, keepTickOldPosition: Boolean = false) {
        physics.forceTeleport(position)
        physics.setRotation(yaw, pitch)
        if (keepTickOldPosition) {
            physics.resetOldPosition()
            physics.resetOldRotation()
        } else {
            physics.resetOld()
        }
        if (renderInfo != null) renderInfo.reset()
    }

    /** Snap of an absolute position: x and z clamped, old values overwritten (entity/interpolation-tracking 10c and 15b). */
    fun clampSnap(position: Vec3d, yaw: Float, pitch: Float, keepTickOldPosition: Boolean = false) = snap(Vec3d(position.x.coerceIn(-MAX_POSITION, MAX_POSITION), position.y, position.z.coerceIn(-MAX_POSITION, MAX_POSITION)), yaw, pitch.coerceIn(-90.0f, 90.0f), keepTickOldPosition)

    private val activeInterpolator: EntityInterpolator? get() = interpolator?.takeIf { it.interpolating }

    /** Interpolation target while interpolating, else the current value (entity/interpolation-tracking 14c and 15b). */
    val currentPosition: Vec3d get() = activeInterpolator?.targetPosition ?: physics.position
    val currentRotation: EntityRotation get() = activeInterpolator?.let { EntityRotation(it.targetYaw, it.targetPitch) } ?: physics.rotation

    /** Known movement a relative teleport resolves against (entity/interpolation-tracking 14c). */
    open val knownMovement: Vec3d get() = primaryPassenger.nullCast<PlayerEntity>()?.takeIf { isAlive }?.knownMovement ?: physics.velocity.unsafe

    /** On ground flag of a movement packet, with the supporting block check. */
    fun setOnGround(onGround: Boolean) {
        physics.onGround = onGround
        physics.updateSupportingBlock(onGround, null)
    }

    /** Relative move and rotation packets (entity/interpolation-tracking 12). */
    fun move(movement: EntityMovement?, rotation: EntityRotation?, onGround: Boolean) {
        val path = movement?.decode(positionBase)?.also { positionBase = it.end }
        if (isLocallyAuthoritative) return
        if (path != null || rotation != null) moveOrInterpolate(path, rotation?.yaw, rotation?.pitch)
        setOnGround(onGround)
    }

    /** Puts the local player back on this vehicle after a snap (entity/interpolation-tracking 13d and 14c). */
    fun repositionPlayer() {
        val player = session.player
        if (!player.isPassengerOf(this)) return
        player.attachment.vehicle?.positionPassenger(player)
        player.physics.resetOld()
        if (player.renderInfo != null) player.renderInfo.reset()
    }

    /** Scale handed to the dynamic attachment overrides (entity/interpolation-tracking 37d). */
    open val attachmentScale: Float get() = 1.0f

    /** Static passenger attachment of seat [index], before rotation (entity/interpolation-tracking 37). */
    open fun passengerPoint(index: Int): Vec3d = EntityAttachments.passenger(type, dimensions.y, index, 1.0f, false)

    /** Passenger attachment of [passenger], rotated by this entity's yaw (entity/interpolation-tracking 36 and 38). */
    open fun passengerAttachment(passenger: Entity): Vec3d = EntityAttachments.rotate(passengerPoint(attachment.indexOf(passenger)), physics.rotation.yaw)

    /** Vehicle attachment before rotation (entity/interpolation-tracking 37b and 39). */
    open fun vehicleAttachment(vehicle: Entity): Vec3d = EntityAttachments.vehicle(type, 1.0f, false)

    /** Rider positioning (entity/interpolation-tracking 35). */
    fun positionPassenger(passenger: Entity) {
        if (passenger.attachment.vehicle !== this) return
        val mount = EntityAttachments.rotate(passenger.vehicleAttachment(this), passenger.physics.rotation.yaw)
        passenger.physics.forceTeleport(physics.position + passengerAttachment(passenger) - mount)
        couple(passenger)
    }

    /** Rider rotation coupling (entity/interpolation-tracking 40). */
    protected open fun couple(passenger: Entity) = Unit

    /** Client-side removal; the world removes it later, outside the entity tick that holds the entity list. */
    open fun discard() {
        if (removed) return
        removed = true
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { session.world.entities.remove(this) }
    }

    /** Frozen by the tick rate manager (entity/client-entities 1). */
    val isFrozen: Boolean get() = session.world.ticks.isFrozen(this)

    fun isPassengerOf(vehicle: Entity): Boolean {
        var current = attachment.vehicle
        while (current != null) {
            if (current === vehicle) return true
            current = current.attachment.vehicle
        }
        return false
    }

    private fun getEntityFlag(bitMask: Int): Boolean {
        return flags.isBitMask(bitMask)
    }

    protected fun setEntityFlag(mask: Int, value: Boolean) {
        var next = data.get(FLAGS_DATA, 0x00)
        next = next and mask.inv()
        if (value) {
            next = next or mask
        }
        flags = next
    }

    @get:SynchronizedEntityData
    open val isOnFire: Boolean
        get() = getEntityFlag(0x01)

    /** Live fire immunity (entity/types). */
    open val isFireImmune: Boolean get() = type.fireImmunity == FireImmunity.IMMUNE

    open fun isInvulnerableTo(source: DamageSource): Boolean {
        if (session.tags.isIn(DAMAGE_TYPE, BYPASSES_INVULNERABILITY, source.type)) return false
        return isFireImmune && session.tags.isIn(DAMAGE_TYPE, IS_FIRE, source.type)
    }

    /** Client-side burning time in ticks (rendering/entity-light-shadows A6a). */
    open var burningTime = 0
        set(value) {
            field = maxOf(value, 0)
        }

    /** Ignites for [ticks] unless already burning at least that long (A6a). */
    open fun ignite(ticks: Int) {
        if (burningTime < ticks) burningTime = ticks
    }

    /** The base tick's fire step: a positive burning time becomes 0 (A6a). */
    fun baseTickFire() {
        if (burningTime > 0) burningTime = 0
    }

    /** Whether the client draws this entity burning (A6). */
    open val showsFire: Boolean get() = !isFireImmune && (isOnFire || burningTime > 0)

    @get:SynchronizedEntityData
    open val isSneaking: Boolean
        get() = getEntityFlag(0x02)

    @get:SynchronizedEntityData
    open val isSprinting: Boolean
        get() = getEntityFlag(0x08)

    var isSwimming: Boolean
        get() = getEntityFlag(0x10)
        set(value) = setEntityFlag(0x10, value)

    @get:SynchronizedEntityData
    var isInvisible: Boolean
        get() = getEntityFlag(0x20)
        set(value) = setEntityFlag(0x20, value)

    @get:SynchronizedEntityData
    val hasGlowingEffect: Boolean
        get() = getEntityFlag(0x40)

    var isFlyingWithElytra: Boolean
        get() = getEntityFlag(0x80)
        set(value) = setEntityFlag(0x80, value)

    @get:SynchronizedEntityData
    open val airSupply: Int
        get() = data.get(AIR_SUPPLY_DATA, 300)

    @get:SynchronizedEntityData
    val customName: ChatComponent? by data(CUSTOM_NAME_DATA, null) { ChatComponent.of(it) }

    @get:SynchronizedEntityData
    open val isNameVisible: Boolean by data(CUSTOM_NAME_VISIBLE_DATA, false) { it.toBoolean() }

    @get:SynchronizedEntityData
    val isSilent: Boolean
        get() = data.get(SILENT_DATA, false)

    private var _hasNoGravity by data(NO_GRAVITY_DATA, false) { it.toBoolean() }

    @get:SynchronizedEntityData
    open val hasGravity: Boolean get() = !_hasNoGravity

    @get:SynchronizedEntityData
    val ticksFrozen: Int by data(TICKS_FROZEN_DATA, 0)

    open val hitboxColor: RGBAColor?
        get() = ChatColors.WHITE


    fun forceTick() {
        try {
            lock.lock()
            preTick()
            tick()
            postTick()
        } finally {
            lock.unlock()
        }
    }

    /** One entity tick per client tick (world/time-weather-sync rule 20, entity/client-entities 1, other/client-lifecycle-telemetry rule 18), also when the timer runs several ticks in one frame; skipped only while another thread holds the entity. */
    fun tryTick(): Boolean {
        if (!lock.lock(TickUtil.INTERVAL / 2)) return false
        try {
            forceTick()
            return true
        } finally {
            lock.unlock()
        }
    }

    open fun draw() {
        renderInfo.draw()
    }

    open fun preTick() {
        physics.storeOld()
        interpolator?.tick(tickSpeed)
        age++
        physics.preTick()
    }

    private val tickSpeed: Float get() = session.world.ticks.relativeSpeed

    open fun tick() {
        assert(initialied) { "Entity was not initialized!" }
        physics.tick()
    }

    open fun postTick() {
        physics.postTick()
        if (renderInfo != null) { // unsafeNull
            renderInfo.tick()
        }
    }

    open fun setObjectData(data: Int) = Unit

    override fun toString(): String {
        return type.toString()
    }

    open fun onAttack(attacker: Entity) = true

    open fun animateHurt(yaw: Float) = Unit

    open fun createPhysics(): EntityPhysics<*> = EntityPhysics(this)

    open fun physics(): EntityPhysics<*> = physics.unsafeCast()

    /** Entity event status (entity/client-entities 52); false when no type in the hierarchy handles [id]. */
    open fun handleEvent(id: Int): Boolean {
        if (id != HONEY_SLIDE_EVENT) return false
        honey(5)
        return true
    }

    /** Whether the entity has a base tick: it runs the sprint emitter and clears the first-tick state (entity/mob-tick-gaps 1 and 6). */
    open val hasBaseTick: Boolean get() = true

    /** Sprint emitter condition (entity/mob-tick-gaps 2). */
    open fun canSprintParticle(): Boolean {
        if (!isSprinting || physics.submersion.heights.isNotEmpty() || removed) return false
        if (this is PlayerEntity && gamemode == Gamemodes.SPECTATOR) return false
        if (this is LivingEntity) return pose != Poses.SNEAKING && health > 0.0
        return data.get(POSE_DATA, Poses.STANDING) != Poses.SNEAKING
    }

    /** Sprint block particle emission step (entity/mob-tick-gaps 5). */
    fun sprintParticles() {
        val below = physics.getOnPosition(EntityPhysics.FALL_OFFSET)
        val state = session.world[below]
        if (state == null || ParticleWorld.isAir(state) || state.block.identifier in LevelEventHandler.INVISIBLE_RENDER) return
        val position = physics.position
        val width = dimensions.x.toDouble()
        var x = position.x + (random.nextDouble() - 0.5) * width
        var z = position.z + (random.nextDouble() - 0.5) * width
        if (position.x.floor != below.x) x = x.coerceIn(below.x.toDouble(), below.x + 1.0)
        if (position.z.floor != below.z) z = z.coerceIn(below.z.toDouble(), below.z + 1.0)
        val velocity = physics.velocity
        particle(BLOCK_PARTICLE, Vec3d(x, position.y + 0.1, z), Vec3d(-4.0 * velocity.x, 1.5, -4.0 * velocity.z), blockData(state))
    }

    /** Water splash effect with this entity's stored [velocity] before the fluid push and the water [surface] (entity/mob-tick-gaps 8). */
    open fun waterSplash(velocity: Vec3d, surface: Double) {
        if (this is PlayerEntity && gamemode == Gamemodes.SPECTATOR) return
        val controller = controllingPassenger
        val v = controller?.physics?.velocity?.let { Vec3d(it.x, it.y, it.z) } ?: velocity
        val speed = splashSpeed(v, controller != null)
        val pitch = 1.0f + (random.nextFloat() - random.nextFloat()) * 0.4f
        if (this is LocalPlayerEntity) localSound(if (speed < 0.25f) PLAYER_SPLASH else PLAYER_SPLASH_HIGH_SPEED, physics.position, speed, pitch, SoundCategories.PLAYER)
        else if (!isSilent) session.world.soundSeeds.nextLong()
        val position = physics.position
        val width = dimensions.x
        val count = splashCount(width)
        for (i in 0 until count) {
            val x = position.x + (2.0 * random.nextDouble() - 1.0) * width
            val z = position.z + (2.0 * random.nextDouble() - 1.0) * width
            particle(BUBBLE_PARTICLE, Vec3d(x, surface, z), Vec3d(v.x, v.y - random.nextDouble() * 0.2f, v.z))
        }
        for (i in 0 until count) {
            val x = position.x + (2.0 * random.nextDouble() - 1.0) * width
            val z = position.z + (2.0 * random.nextDouble() - 1.0) * width
            particle(SPLASH_PARTICLE, Vec3d(x, surface, z), v)
        }
    }

    /** Honey slide and jump particles (entity/combat-visuals 33). */
    protected fun honey(count: Int) {
        val type = session.registries.particleType[BLOCK_PARTICLE] ?: return
        val data = BlockParticleData(session.registries.block[HONEY_BLOCK]?.states?.default, type)
        repeat(count) { particle(BLOCK_PARTICLE, physics.position, data = data) }
    }

    internal fun rebaseChunk(old: Chunk, replacement: Chunk) {
        if (!initialied) return
        physics.replaceChunk(old, replacement)
    }

    override fun init() {
        assert(!initialied) { "Already initialized!" }
        DEFAULT_AABB[this] = createDefaultAABB()
        PHYSICS[this] = createPhysics()
        INTERPOLATOR[this] = createInterpolator()
        forceTeleport(initialPosition)
        forceRotate(initialRotation)
        physics.resetOld()
        if (!RenderingOptions.disabled) {
            RENDER_INFO[this] = EntityRenderInfo(this)
        }
        initialied = true
    }

    open fun onLeashData() = Unit

    /** Projectile deflection rule (entity/mob-client-ticks 2). */
    open fun deflects(projectile: Projectile) = session.tags.isIn(MinecraftTagTypes.ENTITY_TYPE, DEFLECTS_PROJECTILES, type)

    open fun tickRiding() {
        physics.tickRiding()
    }

    /** Average edge length of the current bounding box in double (spec other/gaps-8 statement 23), from the dimensions without one. */
    protected val averageEdge: Double get() = physics.aabb?.let { ((it.max.x - it.min.x) + (it.max.y - it.min.y) + (it.max.z - it.min.z)) / 3.0 } ?: ((dimensions.x * 2.0 + dimensions.y) / 3.0)

    /** [averageEdge], 1 when not a number. */
    protected val boxSize: Double get() = averageEdge.let { if (it.isNaN()) 1.0 else it }

    /** The distance gate at the squared camera distance [distance2] and view scale [viewScale] (spec other/gaps-8, Data and identifiers). */
    open fun rendersAt(distance2: Double, viewScale: Double) = EntityDistanceGates.default(distance2, averageEdge, viewScale)

    /** The scoreboard team this entity belongs to, found by its uuid. */
    open val team: Team? get() = uuid?.let { session.scoreboard.getTeam(it.toString()) }

    /** entity/client-entities 55: visible to a spectator and to a player of its own team that sees friendly invisibles, else unless invisible. */
    open fun isVisibleTo(player: PlayerEntity) = when {
        player.gamemode == Gamemodes.SPECTATOR -> true
        !isInvisible -> true
        else -> team?.canSee(player.additional.team) == true
    }


    companion object {
        const val FIRE_IGNITION = 160
        const val LAVA_IGNITION = 300
        private val DEFLECTS_PROJECTILES = minecraft("deflects_projectiles")
        internal val DAMAGE_TYPE = minecraft("damage_type")
        internal val BYPASSES_INVULNERABILITY = minecraft("bypasses_invulnerability")
        private val IS_FIRE = minecraft("is_fire")
        private val RENDER_INFO = Entity::renderInfo.field
        private val DEFAULT_AABB = Entity::defaultAABB.field
        private val PHYSICS = Entity::class.java.getFieldOrNull("physics")!!.field
        private val INTERPOLATOR = Entity::interpolator.field

        const val HONEY_SLIDE_EVENT = 53

        /** Bubbles and splashes of a water splash of an entity [width] wide (entity/mob-tick-gaps 8.6). */
        fun splashCount(width: Float) = ceil(1.0f + 20.0f * width).toInt()

        /** Splash speed of the controller velocity [v] (entity/mob-tick-gaps 8.2). */
        fun splashSpeed(v: Vec3d, controlled: Boolean) = min(1.0f, sqrt(v.x * v.x * 0.2f + v.y * v.y + v.z * v.z * 0.2f).toFloat() * if (controlled) 0.9f else 0.2f)
        const val MAX_POSITION = 3.0E7
        private val BLOCK_PARTICLE = minecraft("block")
        private val HONEY_BLOCK = minecraft("honey_block")
        private val BUBBLE_PARTICLE = minecraft("bubble")
        private val SPLASH_PARTICLE = minecraft("splash")
        private val PLAYER_SPLASH = minecraft("entity.player.splash")
        private val PLAYER_SPLASH_HIGH_SPEED = minecraft("entity.player.splash.high_speed")
        val FLAGS_DATA = EntityDataField("ENTITY_FLAGS")
        val AIR_SUPPLY_DATA = EntityDataField("ENTITY_AIR_SUPPLY")
        val CUSTOM_NAME_DATA = EntityDataField("ENTITY_CUSTOM_NAME")
        val CUSTOM_NAME_VISIBLE_DATA = EntityDataField("ENTITY_CUSTOM_NAME_VISIBLE")
        val SILENT_DATA = EntityDataField("ENTITY_SILENT")
        val NO_GRAVITY_DATA = EntityDataField("ENTITY_NO_GRAVITY")
        val POSE_DATA = EntityDataField("ENTITY_POSE")
        val TICKS_FROZEN_DATA = EntityDataField("ENTITY_TICKS_FROZEN")
    }
}
