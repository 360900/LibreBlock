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
package org.libreblock.data.entities.entities.player.local

import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.audio.PlayerSounds
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.accounts.Account
import org.libreblock.data.container.equipment.EntityEquipment
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.compass.CompassPosition
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.integrated.IntegratedAttributeModifiers
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.AttackStrengthTracker
import org.libreblock.data.registries.item.behavior.ItemUseState
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.TotemActivation
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.data.registries.statistics.StatisticsCounter
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.EntityModelFactory
import org.libreblock.gui.rendering.entities.renderer.living.player.LocalPlayerRenderer
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.local.LocalConnection
import org.libreblock.physics.ItemUsing
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.recipes.book.ClientRecipeBook
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.KUtil.startInit
import java.util.*

class LocalPlayerEntity(
    account: Account,
    session: PlaySession,
    val keyManagement: SignatureKeyManagement,
    additional: PlayerAdditional = PlayerAdditional(account.username, ping = 0, properties = account.properties, scoreboard = session.scoreboard),
) : PlayerEntity(session, session.registries.entityType[identifier]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, additional), EntityModelFactory<LocalPlayerEntity> {
    override val fitsOldGaps get() = true

    override fun handleEvent(id: Int): Boolean {
        if (id == 9) using = null
        if (id !in 24..28) return super.handleEvent(id)
        permissionLevel = id - 24
        return true
    }

    var healthCondition by observed(HealthCondition())
    var healthReceived = false
    val distortion = ScreenDistortion()
    val hands = HandState()
    val totemActivation = TotemActivation()
    val sleepTimer = HudSpec.SleepTimer()
    var experienceCondition by observed(ExperienceCondition())
    var experienceDisplayStart = HudSpec.EXPERIENCE_UNSET
    var compass by observed(CompassPosition())

    var abilities by observed(Abilities())

    /** Every stored value is capped at 1 while invulnerable (rendering/entity-light-shadows A6a). */
    override var burningTime: Int
        get() = super.burningTime
        set(value) {
            super.burningTime = if (abilities.invulnerable) minOf(value, 1) else value
        }
    var previousGamemode: Gamemodes? = null
    /** The local game mode, separate from the player-list entry's. */
    var localGamemode: Gamemodes by observed(Gamemodes.SURVIVAL)
    /** Spectator by the local game mode; [isSpectator] reads the player-list entry instead. */
    val isLocalSpectator: Boolean get() = localGamemode == Gamemodes.SPECTATOR
    var permissionLevel by observed(0)
    var using: ItemUsing? by observed(null)
    override var reducedDebugInfo by observed(false)
    var showDeathScreen = true
    /** The cause of death no death screen has shown yet. */
    @Volatile var unshownDeath: ChatComponent? = null
    /** Set by game event 12 and the login packet; nothing reads it (other/gaps-7 statement 45). */
    var limitedCrafting = false
    var lastDeathLocation: GlobalPosition? = null
    var portalCooldown = 0
    var postEffects: List<ResourceLocation> = emptyList()
    val itemUse = object : ItemUseState() {
        override var using by this@LocalPlayerEntity::using
    }
    var autoSpinAttackTicks = 0
    var autoSpinAttackDamage = 0.0f

    /** physics/movement 90 and 99: a locally started riptide spin is active before the server's flag arrives. */
    override val isRiptideAttacking: Boolean get() = super.isRiptideAttacking || autoSpinAttackTicks > 0

    /** Created on login and kept across respawns; null before the first login. */
    var statistics: StatisticsCounter? = null

    val items = PlayerItemManager(this)
    var recipeBook = ClientRecipeBook()
    override val equipment: EntityEquipment = EntityEquipment(this, items.inventory.equipment)

    var sounds = PlayerSounds(this)

    /** The keys held now, set every frame; null before the first frame. */
    @Volatile var pressed: PlayerMovementInput? = null

    /** The keys of frames whose due ticks a packet held up, one for each of these ticks. */
    private val held = ArrayDeque<PlayerMovementInput>()
    private var keysRead = false

    /** The [due] ticks could not run in this frame: those without a reading get the one of now. */
    fun holdKeys(due: Int) = synchronized(held) {
        val pressed = pressed ?: return@synchronized
        while (held.size < minOf(due, TickTimer.MAX_TICKS)) held += pressed
    }

    /** Movement is paused or unloaded; its queued readings no longer count. */
    fun dropKeys() = synchronized(held) { held.clear() }

    /** The keys the next tick reads, null before the first frame; a slower tick rate can leave readings for later frames. */
    fun readKeys(): PlayerMovementInput? = synchronized(held) {
        keysRead = true
        held.pollFirst()
    } ?: pressed

    fun startKeys() = synchronized(held) { keysRead = false }

    /** The tick since [startKeys] uses up its reading also when the player did not move, as on a vehicle that stands still. Returns whether more are left. */
    fun endKeys() = synchronized(held) {
        if (!keysRead) held.pollFirst()
        held.isNotEmpty()
    }

    /** The keys of the current tick, the ones the server is told about. */
    var input = PlayerMovementInput()
    var handsBusy = false

    override val clientControlled get() = true

    /** Minecart rotation option (entity/interpolation-tracking 40b). */
    var rotateWithMinecart = false
    override val canRaycast get() = false

    /** entity/mob-tick-gaps 2. */
    override fun canSprintParticle() = super.canSprintParticle() && !abilities.flying

    override val uuid: UUID
        get() = super.uuid ?: session.account.uuid

    /** Negative ids are valid: the translation gives one to an entity an old server calls 0. */
    override var id: Int = NO_ID

    /** The flag bit 0x08 of entity data 0; a local start or stop also replaces the sprint modifier (other/gaps-12 statements 1 and 2). */
    override var isSprinting: Boolean
        get() = super.isSprinting
        set(value) {
            setEntityFlag(0x08, value)
            attributes -= IntegratedAttributeModifiers.SPRINT_SPEED_BOOST
            if (value) attributes += IntegratedAttributeModifiers.SPRINT_SPEED_BOOST
        }

    override val isSneaking: Boolean
        get() = input.sneak

    val reachDistance: Double get() = attributes[MinecraftAttributes.BLOCK_INTERACTION_RANGE]

    val strength = AttackStrengthTracker()
    var attackCounter by strength::attackCounter
    var swapCounter by strength::swapCounter

    /** combat/interaction statement 31: ticks until full attack strength. */
    val attackDelay: Float get() = strength.delay(attributes[MinecraftAttributes.ATTACK_SPEED])

    fun attackStrength(partial: Float) = strength.attackStrengthScale(attributes[MinecraftAttributes.ATTACK_SPEED], partial)
    fun swapStrength(partial: Float) = strength.itemSwapScale(attributes[MinecraftAttributes.ATTACK_SPEED], partial)

    fun resetAttackStrength() {
        strength.resetAll()
        hands.resetSwap()
    }

    override fun preTick() {
        if (health > 0.0 && items.opened?.type?.identifier in EXPERIENCE_SCREENS) experienceDisplayStart = age
        super.preTick()
    }

    override fun tick() {
        if (session.load.tracker != null) return
        if (strength.tick(items.inventory[EquipmentSlots.MAIN_HAND])) hands.resetSwap()
        sleepTimer.tick(isSleeping)
        items.cooldown.tick()
        items.inventory.tick()
        items.opened?.tickWaiting()
        session.camera.interactions.use.tickUsing()
        tickCloak()
        super.tick()
        sounds.tick()
        tickDistortion()
        if (distortion.inPortal) Rendering.current?.let { context -> context.queue += { context.renderer[GUIRenderer]?.gui?.closeInPortal() } }
        tickHands()
    }

    /** The head copies the unwrapped view yaw right after the movement step; body turning then keeps it within the max head yaw (entity/client-entities 26, item/client-behavior 9, other/gaps-11 statement 1.3). */
    override fun movementStep() {
        super.movementStep()
        setHeadRotation(physics.rotation.yaw)
    }

    /** Head of a new local player: 360 × f, previous 0 (other/gaps-11 statement 4.4). */
    fun spawnHead() {
        setHeadRotation(360.0f * random.nextFloat())
        oldHeadYaw = 0.0f
    }

    private fun tickHands() {
        if (session.camera.entity === this) hands.tickSway(physics.rotation.pitch, physics.rotation.yaw)
        val models = Rendering.current?.models?.item?.models
        hands.tick(items.inventory[Hands.MAIN], items.inventory[Hands.OFF], handsBusy, attributes[MinecraftAttributes.ATTACK_SPEED].toFloat()) { models?.handAnimationOnSwap(it) ?: true }
    }

    private fun tickDistortion() {
        if (distortion.tickPortal()) session.world.audio?.play(PORTAL_TRIGGER, null as Vec3d?, 0.25f, 0.8f + 0.4f * random.nextFloat(), SoundCategories.AMBIENT)
        distortion.tickSpin(effectBlend(VisionEffect.Nausea, 1.0f))
    }

    /** The place a server gave while the ride goes on here: it ends there, see [org.libreblock.protocol.via.ViaTranslation.placesRiders]. */
    private var placed: Vec3d? = null
    private var placedTicks = 0

    /** Keeps the current place for the end of the ride, which the server names next. */
    fun keepPlace() {
        placed = physics.position
        placedTicks = PLACE_TICKS
    }

    override fun tickRiding() {
        super.tickRiding()
        if (placed != null && --placedTicks <= 0) placed = null
    }

    override fun onMount(vehicle: Entity) {
        super.onMount(vehicle)
        placed = null
    }

    override fun onDismount(vehicle: Entity) {
        super.onDismount(vehicle)
        handsBusy = false
        placed?.let { standAt(it) }
    }

    /** Runs [change], which takes all passengers off and seats them again: only a ride that is over after it ends at the kept place. */
    fun reseat(change: () -> Unit) {
        val seat = attachment.vehicle
        val place = placed
        placed = null
        change()
        if (place == null) return
        when (attachment.vehicle) {
            null -> standAt(place)
            seat -> placed = place
        }
    }

    private fun standAt(place: Vec3d) {
        placed = null
        forceTeleport(place)
        physics.resetOld()
        @Suppress("SENSELESS_COMPARISON")
        if (renderInfo != null) renderInfo.reset()
    }

    override fun stopSleeping() {
        super.stopSleeping()
        sleepTimer.reset()
    }

    override fun wake() {
        super.wake()
        sleepTimer.wake()
    }

    /** Wakes where the server has already put the player. */
    fun wakeInPlace() {
        getUp()
        sleepTimer.wake()
    }

    override fun draw() = Unit

    fun _draw() {
        super.draw()
    }

    override val usingTicks: Int get() = using?.tick ?: 0

    override val remainingUseTicks: Int get() = itemUse.remainingTicks

    override val health: Double
        get() = healthCondition.hp.toDouble()

    fun applySetHealth(packetHealth: Float, hunger: Int, saturation: Float) {
        val maxHealth = attributes[org.libreblock.data.registries.effects.attributes.MinecraftAttributes.MAX_HEALTH].toFloat()
        val clamped = when {
            packetHealth < 0.0f -> 0.0f
            packetHealth > maxHealth -> maxHealth
            else -> packetHealth
        }
        val stored = healthCondition.hp
        healthCondition = HealthCondition(hp = clamped, hunger = hunger, saturation = saturation)
        if (clamped <= 0.0f && !dead && !removed) die()
        if (!healthReceived) {
            healthReceived = true
            return
        }
        val delta = stored - packetHealth
        if (delta <= 0.0f) {
            if (delta < 0.0f) {
                damageCooldown = HEAL_COOLDOWN
            }
        } else {
            lastHurt = delta
            damageCooldown = DAMAGE_COOLDOWN
            hurtDuration = HURT_DURATION
            hurtTime = HURT_DURATION
        }
    }

    internal fun applyEntityData(index: Int, value: Any?) {
        data[index] = value
        if (index == session.registries.getEntityDataIndex(Entity.POSE_DATA)) refreshDimensions()
        if (index == session.registries.getEntityDataIndex(Entity.FLAGS_DATA)) sounds.flagsSet()
    }

    fun respawn(modifiers: Boolean, entityData: Boolean): LocalPlayerEntity {
        val old = this; val physics = physics()
        val velocity = Vec3d(physics.velocity); val rotation = physics.rotation
        val oldHealth = healthCondition.hp; val oldData = data.snapshot()
        val oldInput = physics.sender.inputFlags; val oldSprinting = isSprinting
        val oldId = id.takeIf { it != NO_ID } ?: session.world.entities.getId(old); val oldUuid = session.world.entities.getUUID(old) ?: uuid
        val inWorld = old in session.world.entities.entities
        old.items.closeForRespawn(); old.items.creative.unload(); old.sounds.removed = true; session.world.entities.remove(old)

        val entry = additional
        val nextProfile = PlayerAdditional(profile.name, ping = 0, displayName = entry.displayName, properties = entry.properties, scoreboard = session.scoreboard)
        val next = LocalPlayerEntity(session.account, session, keyManagement, nextProfile)
        next.localGamemode = localGamemode; next.previousGamemode = previousGamemode; next.random = random
        next.startInit(); next.spawnHead(); next.id = oldId ?: NO_ID
        next.statistics = statistics; next.recipeBook = recipeBook; next.items.respawned(items); next.reducedDebugInfo = reducedDebugInfo; next.showDeathScreen = showDeathScreen
        next.distortion.copyIntensity(distortion); next.totemActivation.copyFrom(totemActivation)
        if (entityData) {
            val defaults = ENTITY_FIELDS.mapNotNull { field ->
                val index = session.registries.getEntityDataIndex(field) ?: return@mapNotNull null
                Triple(field, index, ENTITY_DEFAULTS[field])
            }.sortedBy { it.second }
            for ((field, index, default) in defaults) {
                val value = oldData[index] ?: continue
                if (sameDefault(value, default)) continue
                next.applyEntityData(index, value)
                if (field == LivingEntity.HEALTH_DATA) next.healthCondition = HealthCondition(hp = (value as Number).toFloat())
            }
            val healthIndex = session.registries.getEntityDataIndex(LivingEntity.HEALTH_DATA)
            if (healthIndex == null || healthIndex !in oldData) next.healthCondition = HealthCondition(hp = if (oldHealth.toRawBits() == HEALTH_DEFAULT.toRawBits()) MAX_HEALTH_DEFAULT else oldHealth)
            val nextPhysics = next.physics()
            nextPhysics.velocity.x = velocity.x; nextPhysics.velocity.y = velocity.y; nextPhysics.velocity.z = velocity.z
            nextPhysics.forceSetRotation(rotation); nextPhysics.resetOld(); nextPhysics.sender.respawn(oldSprinting, oldInput)
        } else {
            next.forceRotate(EntityRotation(-180.0f, 0.0f)); next.physics.resetOld()
            next.physics().sender.respawn(false, 0)
        }
        @Suppress("SENSELESS_COMPARISON")
        if (next.renderInfo != null) next.renderInfo.reset()
        attributes.copyTo(next.attributes, modifiers); session.player = next
        if (inWorld || oldId != null) session.world.entities.add(oldId, oldUuid, next)
        session.world.particle?.removeAll(); session.camera.set(next); session.notifyPlayerChanged()
        return next
    }

    fun login(): LocalPlayerEntity {
        items.opened?.close(force = true); items.reset(); items.creative.unload(); sounds.removed = true; session.world.entities.remove(this)
        val nextProfile = PlayerAdditional(profile.name, ping = 0, properties = profile.properties, scoreboard = session.scoreboard)
        val next = LocalPlayerEntity(session.account, session, keyManagement, nextProfile)
        next.random = random; next.startInit()
        @Suppress("SENSELESS_COMPARISON")
        if (next.renderInfo != null) next.renderInfo.reset()
        session.player = next; session.camera.set(next); session.notifyPlayerChanged()
        return next
    }

    override val lastDeathPosition: GlobalPosition? get() = lastDeathLocation

    override fun die() {
        data[LIVING_FLAGS_DATA] = 0
        dead = true
    }

    override fun tickDeath() {
        super.tickDeath()
        if (deathTime == 20) discard()
    }

    fun resetCombatStateForSpawn() {
        healthReceived = false
        hurtTime = 0
        hurtDuration = 0
        damageCooldown = 0
        deathTime = 0
        dead = false
        removed = false
        lastHurt = 0.0f
        pose = Poses.STANDING
    }

    override val mainArm: Arms
        get() = session.profiles.session.mainArm

    override val usingHand: Hands?
        get() = using?.hand

    override val usingItem: ItemStack? get() = using?.stack

    protected override val tracksRemoteUse: Boolean get() = false

    override fun createPhysics() = LocalPlayerPhysics(this)
    override fun physics(): LocalPlayerPhysics = super.physics().unsafeCast()
    override fun create(renderer: EntitiesRenderer) = LocalPlayerRenderer(renderer, this)

    /** Account textures fill in on local worlds and worlds hosted by this client. */
    override val skinProperties: PlayerProperties?
        get() {
            val listed = super.skinProperties
            if (session.connection !is LocalConnection && SingleplayerSessions.manager(session) == null) return listed
            return listed?.takeIf { it.textures != null } ?: session.account.properties
        }

    private companion object {
        const val PLACE_TICKS = 5
        const val NO_ID = -1
        const val HEALTH_DEFAULT = 1.0f
        const val MAX_HEALTH_DEFAULT = 20.0f
        val EXPERIENCE_SCREENS = setOf(minecraft("anvil"), minecraft("enchantment"))
        val PORTAL_TRIGGER = minecraft("block.portal.trigger")
        val ENTITY_DEFAULTS = mapOf(
            Entity.FLAGS_DATA to 0, Entity.AIR_SUPPLY_DATA to 300, Entity.CUSTOM_NAME_VISIBLE_DATA to false, Entity.SILENT_DATA to false, Entity.NO_GRAVITY_DATA to false, Entity.POSE_DATA to Poses.STANDING, Entity.TICKS_FROZEN_DATA to 0, Avatar.MAIN_ARM_DATA to 1, Avatar.SKIN_PARTS_DATA to 0,
        ) + LivingEntity.DATA_DEFAULTS + PlayerEntity.DATA_DEFAULTS
        val ENTITY_FIELDS = ENTITY_DEFAULTS.keys + listOf(Entity.CUSTOM_NAME_DATA, LivingEntity.BED_POSITION_DATA) + PlayerEntity.EXTRA_FIELDS

        fun sameDefault(value: Any, default: Any?): Boolean = when {
            default == null -> false
            value is Float && default is Float -> value.toRawBits() == default.toRawBits()
            value is Number && default is Number && value !is Float && default !is Float -> value.toLong() == default.toLong()
            else -> value == default
        }
    }
}
