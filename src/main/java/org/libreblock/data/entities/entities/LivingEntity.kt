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
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.container.equipment.EntityEquipment
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.entities.EntityEffects.itemData
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityEffects.poof
import org.libreblock.data.entities.EntityEffects.randomX
import org.libreblock.data.entities.EntityEffects.randomY
import org.libreblock.data.entities.EntityEffects.randomZ
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.BedStandUp
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.damage.DamageSource
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.animation.ElytraAnimation
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemoteUseCallbacks
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.entities.entities.properties.StatusEffectProperty
import org.libreblock.data.entities.entities.swing.Swing
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.entities.event.events.damage.DamageEvent
import org.libreblock.data.entities.event.events.damage.DamageListener
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.SteppedInterpolator
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.effects.attributes.EntityAttributes
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.ItemUseLifecycle
import org.libreblock.data.registries.item.behavior.ItemUseState
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

abstract class LivingEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation), DamageListener {

    open val equipment = EntityEquipment(this)
    protected val remoteUse = ItemUseState()
    val effects = StatusEffectProperty()
    val attributes = EntityAttributes(entityType.attributes)

    open val sizeScale: Float
        get() {
            scaleBeforePacket?.let { return it }
            val scale = attributes[MinecraftAttributes.SCALE].toFloat()
            return when (type.identifier) {
                SHULKER -> min(scale, 3.0f)
                HAPPY_GHAST -> min(scale, 1.0f)
                ENDER_DRAGON -> 1.0f
                else -> scale
            }
        }

    open val isBabyForSize: Boolean get() = false

    override val attachmentScale: Float get() = if (isBabyForSize) sizeScale * EntityAttachments.ageScale(type) else sizeScale

    override fun passengerPoint(index: Int) = EntityAttachments.passenger(type, dimensions.y, index, sizeScale, isBabyForSize)

    override fun vehicleAttachment(vehicle: Entity) = EntityAttachments.vehicle(type, sizeScale, isBabyForSize)

    override val clientControlled: Boolean get() = health > 0.0 && super.clientControlled

    private var sizeCache: SizeCache? = null

    override val dimensions: Vec2f
        get() {
            if (pose == Poses.SLEEPING) return SLEEPING_SIZE
            val babyForSize = isBabyForSize
            val scale = sizeScale
            sizeCache?.let { if (it.baby == babyForSize && it.scale == scale) return it.size }
            val size = unscaledSize * scale
            sizeCache = SizeCache(babyForSize, scale, size)
            return size
        }

    private class SizeCache(val baby: Boolean, val scale: Float, val size: Vec2f)

    /** The default size before scaling: the baby size, or the type size. */
    protected val unscaledSize: Vec2f
        get() {
            if (!isBabyForSize) return Vec2f(type.width, type.height)
            val baby = type.babySize ?: return Vec2f(type.width, type.height) * 0.5f
            return Vec2f(baby.width, baby.height)
        }

    protected val unscaledEyeHeight: Float
        get() {
            if (!isBabyForSize) return type.eyeHeight
            return type.babySize?.eyeHeight ?: (type.eyeHeight * 0.5f)
        }

    override val eyeHeight: Float
        get() = if (pose == Poses.SLEEPING) SLEEPING_SIZE.y else standingEyeHeight

    /** The standing-pose eye height, which places a sleeping entity in its bed. */
    val standingEyeHeight: Float get() = unscaledEyeHeight * sizeScale

    override val canRaycast: Boolean get() = super.canRaycast && health > 0.0
    override val name: ChatComponent? get() = super.name

    private var flags by data(LIVING_FLAGS_DATA, 0x00) { it.toInt() }
    protected open val tracksRemoteUse: Boolean get() = true

    init {
        if (tracksRemoteUse) {
            data.observe<Any>(LIVING_FLAGS_DATA) { updateRemoteUsing((it as? Number)?.toInt() ?: 0) }
            updateRemoteUsing(flags)
        }
    }

    private fun updateRemoteUsing(flags: Int) = ItemUseLifecycle.syncFromMetadata(
        remoteUse, flags, { equipment[it.slot] },
    ) { PerItemPredictions.useDuration(it, session.registries) }

    private fun getLivingEntityFlag(bitMask: Int): Boolean {
        return flags.isBitMask(bitMask)
    }

    @get:SynchronizedEntityData
    open var pose: Poses? by data(POSE_DATA, Poses.STANDING)

    @get:SynchronizedEntityData
    open val usingHand: Hands?
        get() = if (remoteUse.active) remoteUse.hand else null

    @get:SynchronizedEntityData // aka using riptide
    open val isRiptideAttacking: Boolean
        get() = getLivingEntityFlag(0x04)

    private val _health: Float by data(HEALTH_DATA, 1.0f)

    @get:SynchronizedEntityData
    open val health: Double
        get() = _health.toDouble()

    /** Healable (other/gaps-5 Part 2). */
    val healable: Boolean get() = health > 0.0 && health < attributes[MinecraftAttributes.MAX_HEALTH]

    /** A local write of the health value, replaced by the next received one. */
    fun heal(amount: Float) {
        data[HEALTH_DATA] = minOf(health.toFloat() + amount, attributes[MinecraftAttributes.MAX_HEALTH].toFloat())
    }

    @get:SynchronizedEntityData
    val effectParticles: List<ParticleData>
        get() = data.get(EFFECT_PARTICLES_DATA, emptyList())

    @get:SynchronizedEntityData
    val effectAmbient: Boolean
        get() = data.getBoolean(EFFECT_AMBIENT_DATA, false)

    @get:SynchronizedEntityData
    val arrowCount: Int by data(ARROW_COUNT_DATA, 0)

    @get:SynchronizedEntityData
    val stingerCount: Int by data(STINGER_COUNT_DATA, 0)

    @get:SynchronizedEntityData
    val absorptionHearts: Int by data(ABSORPTION_HEARTS_DATA, 0)

    @get:SynchronizedEntityData
    val bedPosition: BlockPosition? by data(BED_POSITION_DATA, null)

    open val isSleeping: Boolean
        get() = bedPosition != null

    /** The facing of the bed at the sleeping position, null without a bed there (rendering/entity-models 9 and 11, rendering/camera 20). */
    val bedFacing: Directions?
        get() = bedPosition?.let { session.world[it] }?.takeIf { BedStandUp.isBed(it) }?.getFacing()

    private var firstTick = true

    init {
        data.observe<BlockPosition>(BED_POSITION_DATA) { if (it != null && physics != null) placeInBed(it) } // unsafeNull
    }

    /** Places this entity on the bed at [position] without touching its velocity; false when no complete bed is there. */
    private fun placeInBed(position: BlockPosition): Boolean {
        physics.forceTeleport(BedStandUp.sleepPosition(session.world, position) ?: return false)
        return true
    }

    /** Ends the sleep without waiting for the server: a bed still at the sleeping position is freed and stood up from. */
    open fun stopSleeping() {
        bedPosition?.let { leaveBed(it) }
        getUp()
    }

    protected fun getUp() {
        data[POSE_DATA] = Poses.STANDING
        data[BED_POSITION_DATA] = null
        refreshDimensions()
    }

    private fun leaveBed(bed: BlockPosition) {
        val world = session.world
        val state = world[bed]?.takeIf { BedStandUp.isBed(it) } ?: return
        world.setBlock(bed, state.withProperties(BlockProperties.BED_OCCUPIED to false), playerCaused = false, updateNeighbors = true)
        if (BedStandUp.isStraw(state)) world.setBlock(bed, null, playerCaused = false, updateNeighbors = true)
        val position = BedStandUp.find(this, bed, state.getFacing())
        physics.forceTeleport(position)
        physics.setRotation(BedStandUp.yaw(position, bed), 0.0f)
    }

    override val hitboxColor: RGBAColor?
        get() = when {
            isInvisible -> ChatColors.GREEN
            else -> super.hitboxColor
        }

    override fun createPhysics(): LivingEntityPhysics<*> = LivingEntityPhysics(this)

    val swing = Swing()

    var hurtTime = 0
    var hurtDuration = 0
    var hurtDirection = 0.0f
    var deathTime = 0
    var damageCooldown = 0
    var dead = false
    var lastHurt = 0.0f
    var lastHurtMob: Entity? = null
    private var _lastDamageSource: DamageSource? = null
    var lastDamageTime = 0L
    val lastDamageSource: DamageSource?
        get() {
            if (session.world.time.age - lastDamageTime > LAST_DAMAGE_EXPIRY) _lastDamageSource = null
            return _lastDamageSource
        }

    private var appliedScale = 1.0f
    private var scaleBeforePacket: Float? = null

    /** The attribute changes on receipt; the box and the eyes follow at the end of the tick, or with another change of the size. */
    internal fun deferScaleRefresh() {
        scaleBeforePacket = sizeScale
    }

    override fun refreshDimensions() {
        scaleBeforePacket = null
        super.refreshDimensions()
        appliedScale = sizeScale
    }

    var bodyYaw = 0.0f
    var oldBodyYaw = 0.0f
    var oldHeadYaw = 0.0f
    private var headTarget = 0.0f
    private var headSteps = 0

    /** Body yaw setter; the body rotation controls write [bodyYaw] directly. */
    open fun rotateBody(yaw: Float) {
        bodyYaw = yaw
    }

    val walk = WalkAnimation()
    var swimAmount = 0.0f
        private set
    var oldSwimAmount = 0.0f
        private set

    /** The swimming pose, or the gliding one without the gliding flag. */
    val isVisuallySwimming get() = pose == Poses.SWIMMING || pose == Poses.ELYTRA_FLYING && !isFlyingWithElytra

    var fallFlyTicks = 0
        private set

    open val isDeadOrDying: Boolean get() = health <= 0.0 || dead

    open val redOverlay: Boolean get() = hurtTime > 0 || deathTime > 0

    open val deathFlipAngle: Float get() = 90.0f

    open val usingItem: ItemStack? get() = remoteUse.stack

    open val usingTicks: Int get() = remoteUse.elapsedTicks

    open val remainingUseTicks: Int get() = remoteUse.remainingTicks

    /** Using an item with `minecraft:blocks_attacks` for at least its block delay (entity/combat-visuals 22). */
    val isBlocking: Boolean
        get() {
            val delay = ItemData.blockDelaySeconds(usingItem ?: return false) ?: return false
            return usingTicks >= Math.round(delay * 20.0f)
        }
    override val isAlive: Boolean get() = !removed && health > 0.0

    /** Max difference between head and body yaw (entity/client-entities 26). */
    open val maxBodyDifference: Float get() = 50.0f
    protected open val walkOmnidirectional: Boolean get() = false
    protected open val walkFactor: Float get() = 0.4f
    protected open val walkScale: Float get() = if (isBabyForSize) 3.0f else 1.0f
    protected open fun walkTarget(distance: Float) = min(distance * 4.0f, 1.0f)

    override fun createInterpolator(): EntityInterpolator? = type.updateInterval.let { SteppedInterpolator(this, it, it) }

    override fun lerpHeadTo(headYaw: Float) {
        headTarget = headYaw
        headSteps = HEAD_STEPS
    }

    /** Ignition scaled by the burning time attribute (rendering/entity-light-shadows A6a). */
    override fun ignite(ticks: Int) = super.ignite(ceil(ticks * attributes[MinecraftAttributes.BURNING_TIME]).toInt())

    override fun onSpawn(headYaw: Float) {
        clampSnap(physics.position, physics.rotation.yaw, physics.rotation.pitch)
        bodyYaw = headYaw
        oldBodyYaw = headYaw
        setHeadRotation(headYaw)
        oldHeadYaw = headYaw
    }

    fun tickHeadLerp() {
        if (headSteps <= 0) return
        setHeadRotation(EntityAngles.lerpAngle(1.0 / headSteps, physics.headYaw.toDouble(), headTarget.toDouble()).toFloat())
        headSteps--
    }

    private fun isInDeathRange(): Boolean {
        val player = session.player.physics.positionInfo.chunkPosition
        val chunk = physics.positionInfo.chunkPosition
        return maxOf(abs(player.x - chunk.x), abs(player.z - chunk.z)) <= session.world.view.serverSimulationDistance
    }

    protected open fun baseTick() {
        swing.tick()
        baseTickFire()
        physics.baseTick()
        if (hurtTime > 0) hurtTime--
        if (damageCooldown > 0) damageCooldown--
        if (isDeadOrDying && isInDeathRange()) tickDeath()
        oldHeadYaw = physics.headYaw
        oldBodyYaw = bodyYaw
        oldSwimAmount = swimAmount
        swimAmount = (if (isVisuallySwimming) swimAmount + 0.09f else swimAmount - 0.09f).coerceIn(0.0f, 1.0f)
        effects.tick()
        tickEffectParticles()
    }

    /** Effect particles from the synced list (entity/effects 31). */
    fun tickEffectParticles() {
        val particles = effectParticles
        if (particles.isEmpty() || random.nextInt((if (isInvisible) 15 else 4) * (if (effectAmbient) 5 else 1)) != 0) return
        val data = particles[random.nextInt(particles.size)]
        particle(data.type.identifier, Vec3d(randomX(0.5), randomY(), randomZ(0.5)), EFFECT_PARTICLE_VELOCITY, data)
    }

    /** Update effect packet: immunity and blend start (entity/effects 5 and 6). */
    fun addEffect(effect: StatusEffectInstance, blend: Boolean) {
        val immune = IMMUNITIES[effect.type.identifier]
        if (immune != null && session.tags.isIn(MinecraftTagTypes.ENTITY_TYPE, immune, type)) return
        effects.add(effect, blend)
    }

    /** Blend factor of [effect] at [partial], 0 without it (entity/effects 14). */
    fun effectBlend(effect: StatusEffectType, partial: Float): Float {
        val instance = effects[effect] ?: return 0.0f
        if (removed) instance.snapBlend()
        return instance.blend(partial)
    }

    fun updateWalkAnimation() {
        if (attachment.vehicle != null || !isAlive) return walk.stop()
        val position = physics.position
        val old = physics.oldPosition
        val x = (position.x - old.x).toFloat()
        val y = if (walkOmnidirectional) (position.y - old.y).toFloat() else 0.0f
        val z = (position.z - old.z).toFloat()
        walk.update(walkTarget(sqrt(x * x + y * y + z * z)), walkFactor, walkScale)
    }

    /** Body yaw target from the horizontal movement (entity/client-entities 25). */
    private fun bodyTarget(): Float {
        val yaw = physics.rotation.yaw
        if (swing.value > 0.0f) return yaw
        val position = physics.position
        val old = physics.oldPosition
        val x = position.x - old.x
        val z = position.z - old.z
        if (!((x * x + z * z).toFloat() > WALK_DIRECTION_THRESHOLD)) return bodyYaw // also not-a-number, which would stay
        val walk = atan2(z, x).toFloat() * (180.0f / PI.toFloat()) - 90.0f
        val difference = abs(VanillaMath.wrapDegrees(yaw) - walk)
        return if (difference > 95.0f && difference < 265.0f) walk - 180.0f else walk
    }

    /** Default turning (entity/client-entities 26). */
    open fun turnBody(target: Float) {
        bodyYaw += VanillaMath.wrapDegrees(target - bodyYaw) * 0.3f
        val difference = VanillaMath.wrapDegrees(physics.rotation.yaw - bodyYaw)
        val max = maxBodyDifference
        if (abs(difference) > max) bodyYaw += difference - sign(difference) * max
    }

    protected open fun tickAfterBody() = Unit

    var lastKineticHit = Int.MIN_VALUE.toLong()

    val elytra = ElytraAnimation()

    /** Movement step (entity/client-entities 24). */
    protected open fun movementStep() = super.tick()

    private fun tickRemoteUse() {
        if (!remoteUse.active) return
        val callbacks = RemoteUseCallbacks(this, remoteUse)
        ItemUseLifecycle.tick(callbacks) { stack, remaining -> remoteUseTick(callbacks, stack, remaining) }
    }

    protected open fun remoteUseTick(callbacks: RemoteUseCallbacks, stack: ItemStack, remaining: Int) = ItemUseLifecycle.defaultUseTick(callbacks, stack, remaining)

    override fun tick() {
        if (firstTick) {
            firstTick = false
            bedPosition?.let { if (!placeInBed(it)) stopSleeping() }
        }
        baseTick()
        tickRemoteUse()
        movementStep()
        turnBody(bodyTarget())
        physics.rebaseOld()
        oldBodyYaw = EntityAngles.rebase(bodyYaw, oldBodyYaw)
        oldHeadYaw = EntityAngles.rebase(physics.headYaw, oldHeadYaw)
        fallFlyTicks = if (isFlyingWithElytra) fallFlyTicks + 1 else 0
        if (bedPosition != null) physics.setRotation(physics.rotation.yaw, 0.0f)
        elytra.tick(this)
        tickAfterBody()
        scaleBeforePacket = null
        if (sizeScale != appliedScale) refreshDimensions()
    }

    /** Spec rendering/camera rules 48 and 49. */
    fun startSwing(hand: Hands, type: SwingTypes = SwingTypes.WHACK, duration: Int = SwingTypes.DEFAULT_DURATION): Boolean {
        val haste = listOfNotNull(effects[MiningEffect.Haste]?.amplifier, effects[OtherEffect.ConduitPower]?.amplifier).maxOrNull()
        return swing.start(hand, type, duration, Swing.adjust(duration, haste, effects[MiningEffect.MiningFatigue]?.amplifier))
    }

    protected open fun tickDeath() {
        deathTime++
    }

    /** Hurt animation packet (entity/combat-visuals 5). */
    override fun animateHurt(yaw: Float) {
        if (this is PlayerEntity) hurtDirection = yaw
        hurtDuration = HURT_DURATION
        hurtTime = HURT_DURATION
    }

    val activelyRiding: Boolean get() = false

    fun swingAnimation(partial: Float): Float = swing.value(partial)

    val swingingHand: Hands get() = swing.hand

    val swingType: SwingTypes get() = swing.type

    override fun physics(): LivingEntityPhysics<*> = super.physics().unsafeCast()

    override fun onDamage(type: DamageEvent) {
        hurtTime = HURT_DURATION
        this.renderer?.nullCast<DamageListener>()?.onDamage(type)
    }

    /** Damage event packet (entity/client-entities 33, entity/combat-visuals 4). */
    open fun onDamageEvent(source: DamageSource? = null) {
        walk.hurt()
        damageCooldown = DAMAGE_COOLDOWN
        hurtDuration = HURT_DURATION
        hurtTime = HURT_DURATION
        if (source != null) {
            _lastDamageSource = source
            lastDamageTime = session.world.time.age
            if (session.tags.isIn(DAMAGE_TYPE, NO_HURT_SOUND, source.type)) return
        }
        val sound = hurtSound ?: return
        val pitch = (random.nextFloat() - random.nextFloat()) * 0.2f + 1.0f
        entitySound(if (this is PlayerEntity) source?.type?.hurtSound ?: sound else sound, 1.0f, pitch)
    }

    open val hurtSound: ResourceLocation? get() = minecraft("entity.${type.identifier.path}.hurt")
    open val deathSound: ResourceLocation? get() = minecraft("entity.${type.identifier.path}.death")

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            2 -> Unit
            3 -> {
                deathSound?.let { entitySound(it, 1.0f, (random.nextFloat() - random.nextFloat()) * 0.2f + 1.0f) }
                if (this !is PlayerEntity) {
                    data[HEALTH_DATA] = 0.0f
                    if (!dead && !removed) die()
                }
            }

            46 -> teleportParticles()
            47, 48, 49, 50, 51, 52, 65, 68 -> breakItem(BREAK_SLOTS[id]!!)
            54 -> honey(10)
            55 -> {
                val main = equipment[EquipmentSlots.MAIN_HAND]
                equipment[EquipmentSlots.MAIN_HAND] = equipment[EquipmentSlots.OFF_HAND]
                equipment[EquipmentSlots.OFF_HAND] = main
            }

            60 -> poof()
            67 -> {
                val position = physics.position
                val eye = position.y + eyeHeight
                repeat(8) {
                    val x = random.nextDouble() - random.nextDouble()
                    val y = random.nextDouble() - random.nextDouble()
                    val z = random.nextDouble() - random.nextDouble()
                    particle(BUBBLE, Vec3d(position.x + x, eye + y, position.z + z), Vec3d(physics.velocity.x, physics.velocity.y, physics.velocity.z))
                }
            }

            else -> return super.handleEvent(id)
        }
        return true
    }

    /** Local death state of entity event 3; the local player keeps its pose and bed. */
    protected open fun die() {
        if (bedPosition != null) stopSleeping()
        data[LIVING_FLAGS_DATA] = 0
        dead = true
        data[POSE_DATA] = Poses.DYING
    }

    private fun teleportParticles() {
        val old = physics.oldPosition
        val position = physics.position
        val width = dimensions.x.toDouble()
        val height = dimensions.y.toDouble()
        for (i in 0 until 128) {
            val k = i / 127.0
            val velocity = Vec3d((random.nextFloat() - 0.5f) * 0.2f, (random.nextFloat() - 0.5f) * 0.2f, (random.nextFloat() - 0.5f) * 0.2f)
            val x = EntityAngles.lerp(k, old.x, position.x) + (random.nextDouble() - 0.5) * width * 2.0
            val y = EntityAngles.lerp(k, old.y, position.y) + random.nextDouble() * height
            val z = EntityAngles.lerp(k, old.z, position.z) + (random.nextDouble() - 0.5) * width * 2.0
            particle(PORTAL, Vec3d(x, y, z), velocity)
        }
    }

    /** Item break (entity/client-entities 53, entity/combat-visuals 31). */
    private fun breakItem(slot: EquipmentSlots) {
        val stack = equipment[slot] ?: return
        val position = physics.position
        val sound = EntityEffects.soundId(session, InteractionComponents[stack, BREAK_SOUND, session.registries])
        if (sound != null && !isSilent) localSound(sound, position, 0.8f, 0.8f + random.nextFloat() * 0.4f)
        val data = itemData(stack)
        val pitch = physics.rotation.pitch
        val yaw = physics.rotation.yaw
        val eye = position.y + eyeHeight
        repeat(5) {
            var velocity = Vec3d((random.nextFloat() - 0.5) * 0.1, random.nextFloat() * 0.1 + 0.1, 0.0)
            val y = -random.nextFloat() * 0.6 - 0.3
            var offset = Vec3d((random.nextFloat() - 0.5) * 0.3, y, 0.6)
            velocity = EntityAngles.rotateItemParticle(velocity, pitch, yaw)
            offset = EntityAngles.rotateItemParticle(offset, pitch, yaw)
            particle(EntityEffects.ITEM, Vec3d(position.x, eye, position.z) + offset, velocity.plus(y = 0.05), data)
        }
    }

    companion object {
        const val HURT_DURATION = 10
        const val DAMAGE_COOLDOWN = 20
        const val HEAL_COOLDOWN = 10
        const val LAST_DAMAGE_EXPIRY = 40L
        const val HEAD_STEPS = 3
        private val BUBBLE = minecraft("bubble")
        private val PORTAL = minecraft("portal")
        private val BREAK_SOUND = minecraft("break_sound")
        private val DAMAGE_TYPE = minecraft("damage_type")
        private val NO_HURT_SOUND = minecraft("no_hurt_sound")
        private val BREAK_SLOTS = EquipmentSlots.VALUES.associateBy { it.breakEvent }
        const val WALK_DIRECTION_THRESHOLD = 0.0025000002f
        private val SLEEPING_SIZE = Vec2f(0.2f, 0.2f)
        private val EFFECT_PARTICLE_VELOCITY = Vec3d(1.0, 1.0, 1.0)
        private val IMMUNITIES = listOf("infested", "freezing", "oozing", "regeneration", "poison", "wither", "weakness").associate { minecraft(it) to minecraft("immune_to_$it") }
        private val SHULKER = org.libreblock.data.registries.identified.Namespaces.minecraft("shulker")
        private val HAPPY_GHAST = org.libreblock.data.registries.identified.Namespaces.minecraft("happy_ghast")
        private val ENDER_DRAGON = org.libreblock.data.registries.identified.Namespaces.minecraft("ender_dragon")
        val LIVING_FLAGS_DATA = EntityDataField("LIVING_ENTITY_FLAGS")
        internal val HEALTH_DATA = EntityDataField("LIVING_ENTITY_HEALTH")
        private val EFFECT_PARTICLES_DATA = EntityDataField("LIVING_ENTITY_EFFECT_COLOR")
        private val EFFECT_AMBIENT_DATA = EntityDataField("LIVING_ENTITY_EFFECT_AMBIENCE")
        private val ARROW_COUNT_DATA = EntityDataField("LIVING_ENTITY_ARROW_COUNT")
        private val STINGER_COUNT_DATA = EntityDataField("LIVING_ENTITY_STINGER_COUNT")
        private val ABSORPTION_HEARTS_DATA = EntityDataField("LIVING_ENTITY_ABSORPTION_HEARTS")
        internal val BED_POSITION_DATA = EntityDataField("LIVING_ENTITY_BED_POSITION")
        internal val DATA_DEFAULTS = mapOf(LIVING_FLAGS_DATA to 0, HEALTH_DATA to 1.0f, EFFECT_PARTICLES_DATA to emptyList<Any>(), EFFECT_AMBIENT_DATA to false, ARROW_COUNT_DATA to 0, STINGER_COUNT_DATA to 0)
    }
}
