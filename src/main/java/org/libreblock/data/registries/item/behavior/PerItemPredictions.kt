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

package org.libreblock.data.registries.item.behavior

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Arms.Companion.opposite
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.enchantment.EnchantmentValues
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.instrument.InstrumentUse
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.light.engine.CheckSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import org.libreblock.util.math.SineTable
import java.util.Random
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Per-item use durations, animations, and client predictions (spec item/client-behavior statements 13-29b).
 */
object PerItemPredictions {
    private val SPYGLASS_USE = minecraft("item.spyglass.use")
    private val SPYGLASS_STOP = minecraft("item.spyglass.stop_using")
    private val BRUSH_GENERIC = minecraft("item.brush.brushing.generic")
    private val BUNDLE_REMOVE_ONE = minecraft("item.bundle.remove_one")
    private val BOTTLE_FILL = minecraft("item.bottle.fill")
    private val HONEYCOMB_WAX_ON = minecraft("item.honeycomb.wax_on")
    private val GROWING_PLANT_CROP = minecraft("block.growing_plant.crop")
    private val PLAYER_ENTITY = minecraft("player")

    private val THROWABLES = setOf(
        "ender_pearl", "wind_charge", "snowball", "ice_ball", "egg", "experience_bottle", "splash_potion", "lingering_potion",
    )

    private val MINECARTS = setOf(
        "minecart", "chest_minecart", "furnace_minecart", "tnt_minecart", "hopper_minecart", "command_block_minecart",
    )

    /** Statement 13: effective use duration in ticks (subclass overrides take precedence over components). */
    fun useDuration(stack: ItemStack, registries: Registries? = null): Int {
        val path = stack.item.identifier.path
        return when {
            path == "bow" || path == "crossbow" || path == "trident" -> 72000
            path == "spyglass" -> 1200
            path == "brush" -> 200
            isBundle(path) -> 200
            path == "goat_horn" -> goatHornDuration(stack, registries)
            path == "ender_eye" -> 0
            else -> ItemUseLifecycle.baseUseDuration(stack)
        }
    }

    /** Statement 13: effective use animation name. */
    fun useAnimation(stack: ItemStack): String {
        val path = stack.item.identifier.path
        return when {
            path == "bow" -> "bow"
            path == "crossbow" -> "crossbow"
            path == "trident" -> "trident"
            path == "spyglass" -> "spyglass"
            path == "brush" -> "brush"
            isBundle(path) -> "bundle"
            path == "goat_horn" -> "toot_horn"
            path == "ender_eye" -> "none"
            else -> ItemUseLifecycle.baseUseAnimation(stack)
        }
    }

    /** Statement 6 & 17: only crossbows report use-on-release. */
    fun useOnRelease(stack: ItemStack): Boolean = stack.item.identifier.path == "crossbow"

    fun isBundle(itemPath: String): Boolean = itemPath == "bundle" || itemPath.endsWith("_bundle")

    fun isBoatOrRaft(itemPath: String): Boolean = itemPath.endsWith("_boat") || itemPath == "bamboo_raft" || itemPath == "bamboo_chest_raft"

    fun isMinecart(itemPath: String): Boolean = itemPath in MINECARTS

    fun isSpawnEgg(itemPath: String): Boolean = itemPath.endsWith("_spawn_egg")

    /** Statement 29.4 with entity/types (Creation and peaceful): a known type spawns unless the level is peaceful and the type is not allowed in peaceful. */
    fun canSpawn(type: EntityType?, peaceful: Boolean): Boolean = type != null && (!peaceful || type.peaceful)

    /** Statement 16: bow release power in single precision. */
    fun bowPower(heldTicks: Int): Float {
        val f = heldTicks.toFloat() / 20.0f
        val p = (f * f + f * 2.0f) / 3.0f
        return min(p, 1.0f)
    }

    /** Statement 16: bow release prediction. */
    fun releaseBow(heldTicks: Int, hasAmmo: Boolean, levelRandom: Random): Boolean {
        if (!hasAmmo) return false
        val power = bowPower(heldTicks)
        if (power < 0.1f) return false
        levelRandom.nextFloat()
        return true
    }

    /** Statement 17: crossbow charge duration in ticks from Quick Charge level (0..5+). */
    fun crossbowChargeDuration(quickChargeLevel: Int): Int {
        val chargeTime = max(0.0f, 1.25f - 0.25f * quickChargeLevel)
        return floor(chargeTime * 20.0f).toInt()
    }

    fun crossbowChargeDuration(stack: ItemStack, random: Random, registries: Registries? = null): Int {
        val effects = enchantmentEffects(stack, "crossbow_charge_time", registries)
        if (effects != null) registries?.evaluateSynced { EnchantmentValues.crossbowChargeTicks(effects, random) }?.let { return it }
        return crossbowChargeDuration(ItemData.enchantment(stack, "minecraft:quick_charge", registries))
    }

    /** The [effect] value effects of the stack's enchantments with their levels; null without synchronized enchantments (data/synced-registries, 5.13). */
    fun enchantmentEffects(stack: ItemStack, effect: String, registries: Registries?): List<Pair<Any?, Int>>? {
        val data = registries?.syncedData?.get(ENCHANTMENT) ?: return null
        return enchantmentEffects(stack, effect, data) { registries.enchantment.getOrNull(it)?.identifier }
    }

    /** The [effect] value effects of the stack's enchantments with their levels, read from the synchronized enchantment [data]; [enchantmentId] names network ids. */
    fun enchantmentEffects(stack: ItemStack, effect: String, data: Map<ResourceLocation, Any?>, enchantmentId: (Int) -> ResourceLocation?): List<Pair<Any?, Int>> {
        val enchantments = ItemData[stack, "minecraft:enchantments"] as? Map<*, *> ?: return emptyList()
        return enchantments.mapNotNull { (key, level) ->
            val id = if (key is Int) enchantmentId(key) else ResourceLocation.of(key.toString())
            ((data[id] as? Map<*, *>)?.get("effects") as? Map<*, *>)?.let { EnchantmentValues.component(it, effect) }?.let { it to (level as Number).toInt() }
        }
    }

    /** Whether the worn [stack] stays put: used by equipping item use, armour and mount menu slots and entity interactions alike. */
    fun preventsArmorChange(stack: ItemStack, registries: Registries?) = preventsArmorChange(stack, registries?.syncedData?.get(ENCHANTMENT)) { registries?.enchantment?.getOrNull(it)?.identifier }

    /** An enchantment with the `prevent_armor_change` effect; without synchronized enchantment [data], Curse of Binding as a component or in legacy item data. */
    fun preventsArmorChange(stack: ItemStack, data: Map<ResourceLocation, Any?>?, enchantmentId: (Int) -> ResourceLocation?): Boolean {
        if (data != null) return enchantmentEffects(stack, "prevent_armor_change", data, enchantmentId).isNotEmpty()
        val enchantments = ItemData[stack, "minecraft:enchantments"] as? Map<*, *>
        val bound = enchantments?.any { (key, level) -> (if (key is Int) enchantmentId(key) else ResourceLocation.of(key.toString())) == BINDING_CURSE && ((level as? Number)?.toInt() ?: 0) > 0 } == true
        return bound || stack.enchanting.enchantments.keys.any { it.identifier == BINDING_CURSE }
    }

    private val ENCHANTMENT = minecraft("enchantment")
    private val BINDING_CURSE = minecraft("binding_curse")

    /** rendering/entity-models 25: the used ticks, clamped to the charge duration, divided by that duration. */
    internal fun crossbowChargeProgress(stack: ItemStack, usedTicks: Float, random: Random, registries: Registries? = null): Float {
        val duration = crossbowChargeDuration(stack, random, registries)
        return chargeFraction(usedTicks.coerceIn(0.0f, duration.toFloat()), duration)
    }

    /** A charge that takes no time is at its end from the start. */
    fun chargeFraction(used: Float, duration: Int) = if (duration <= 0) 1.0f else used / duration

    /** Statement 17: crossbow release check. */
    fun releaseCrossbow(stack: ItemStack, remainingTicks: Int, random: Random, registries: Registries? = null): Boolean {
        val duration = crossbowChargeDuration(stack, random, registries)
        val elapsed = 72000 - remainingTicks
        val ratio = elapsed.toFloat() / duration.toFloat()
        val progress = if (ratio > 1.0f) 1.0f else ratio
        return progress >= 1.0f && ItemData.templates(stack, "minecraft:charged_projectiles").isNotEmpty()
    }

    /** Statement 18: trident next-damage-breaks check. */
    fun nextDamageBreaks(stack: ItemStack): Boolean {
        if (!ItemData.isDamageable(stack)) return false
        val maxDamage = ItemData.maxDamage(stack) ?: return false
        val damage = (ItemData.damage(stack) ?: 0).coerceIn(0, maxDamage)
        return damage >= maxDamage - 1
    }

    /** Statement 18: riptide spin attack strength (1.5, 2.25, 3.0 for levels 1..3; 0 when absent). */
    fun riptideSpinStrength(riptideLevel: Int): Float =
        if (riptideLevel <= 0) 0.0f else 1.5f + 0.75f * (riptideLevel - 1)

    fun riptideSpinStrength(stack: ItemStack, registries: Registries? = null): Float {
        val effects = enchantmentEffects(stack, "trident_spin_attack_strength", registries)
        if (effects != null) registries?.evaluateSynced { effects.fold(0.0f) { strength, (effect, level) -> EnchantmentValues.apply(effect, level, strength) } }?.let { return it }
        return riptideSpinStrength(ItemData.enchantment(stack, "minecraft:riptide", registries))
    }

    data class RiptideLaunch(
        val velocityDelta: Vec3d,
        val spinTicks: Int = 20,
        val spinDamage: Float = 8.0f,
        val groundLiftY: Double = 0.0,
    )

    /** Statement 18: trident release prediction; returns non-null [RiptideLaunch] when riptide launches locally. */
    fun releaseTrident(
        stack: ItemStack,
        remainingTicks: Int,
        riptideStrength: Float,
        inWaterOrRain: Boolean,
        ridingVehicle: Boolean,
        onGround: Boolean,
        yaw: Float,
        pitch: Float,
    ): RiptideLaunch? {
        if (72000 - remainingTicks < 10) return null
        if (nextDamageBreaks(stack)) return null
        if (riptideStrength <= 0.0f) return null
        if (!inWaterOrRain || ridingVehicle) return null

        val yawRad = (yaw * VanillaMath.DEGREES_TO_RADIANS).toDouble()
        val pitchRad = (pitch * VanillaMath.DEGREES_TO_RADIANS).toDouble()
        val vx = -SineTable.sin(yawRad) * SineTable.cos(pitchRad)
        val vy = -SineTable.sin(pitchRad)
        val vz = SineTable.cos(yawRad) * SineTable.cos(pitchRad)
        val len = sqrt((vx * vx + vy * vy + vz * vz).toDouble()).toFloat()
        val scale = riptideStrength / len
        return RiptideLaunch(
            velocityDelta = Vec3d((vx * scale).toDouble(), (vy * scale).toDouble(), (vz * scale).toDouble()),
            spinTicks = 20,
            spinDamage = 8.0f,
            groundLiftY = if (onGround) 1.1999999f.toDouble() else 0.0,
        )
    }

    /** Statement 20: spyglass start / stop sounds. */
    fun startSpyglass(callbacks: ItemUseCallbacks, hand: Hands, stack: ItemStack): ItemUseOutcome {
        callbacks.playPlayerSound(SPYGLASS_USE, 1.0f, 1.0f)
        callbacks.state.start(hand, stack, 1200)
        return ItemUseOutcome.consume(stack)
    }

    fun stopSpyglass(callbacks: ItemUseCallbacks) {
        callbacks.playPlayerSound(SPYGLASS_STOP, 1.0f, 1.0f)
    }

    /** Statement 21: brush stroke timing check (first at r = 196, then 186, 176, ...). */
    fun isBrushStrokeTick(remainingTicks: Int): Boolean {
        if (remainingTicks < 0) return false
        val elapsed = 200 - remainingTicks + 1
        return elapsed % 10 == 5
    }

    data class BrushDustParticle(val position: Vec3d, val velocity: Vec3d)

    /** Statement 21: compute 7..11 brush dust particles for a brush stroke. */
    fun brushDustParticles(
        hitPoint: Vec3d,
        face: Directions,
        brushingHand: Hands,
        mainArm: Arms,
        prevPitch: Float,
        prevYaw: Float,
        levelRandom: Random,
    ): List<BrushDustParticle> {
        val count = 7 + levelRandom.nextInt(5)
        val eps = 1.0E-6f.toDouble()
        val pos = Vec3d(
            hitPoint.x - if (face == Directions.WEST) eps else 0.0,
            hitPoint.y,
            hitPoint.z - if (face == Directions.NORTH) eps else 0.0,
        )
        val arm = if (brushingHand == Hands.MAIN) mainArm else mainArm.opposite
        val armSign = if (arm == Arms.RIGHT) 1.0 else -1.0
        val view = ItemBehaviorHelpers.viewVector(prevPitch, prevYaw)
        val delta = when (face) {
            Directions.UP, Directions.DOWN -> Vec3d(view.z, 0.0, -view.x)
            Directions.NORTH -> Vec3d(1.0, 0.0, -0.1)
            Directions.SOUTH -> Vec3d(-1.0, 0.0, 0.1)
            Directions.WEST -> Vec3d(-0.1, 0.0, -1.0)
            Directions.EAST -> Vec3d(0.1, 0.0, 1.0)
        }
        return List(count) {
            val ux = levelRandom.nextDouble()
            val uz = levelRandom.nextDouble()
            BrushDustParticle(pos, Vec3d(delta.x * armSign * 3.0 * ux, 0.0, delta.z * armSign * 3.0 * uz))
        }
    }

    fun brushSoundForBlock(blockPath: String): ResourceLocation = when (blockPath) {
        "suspicious_sand" -> minecraft("item.brush.brushing.sand")
        "suspicious_gravel" -> minecraft("item.brush.brushing.gravel")
        else -> BRUSH_GENERIC
    }

    /** Statement 22: goat horn instrument fields and duration. */
    data class InstrumentInfo(val sound: ResourceLocation?, val useDurationSeconds: Float, val range: Float)

    fun instrumentInfo(stack: ItemStack, registries: Registries? = null): InstrumentInfo? {
        val raw = ItemData[stack, "minecraft:instrument"] ?: return null
        val map = registries?.let { SyncedData.entry(it, minecraft("instrument"), raw) } ?: when (raw) {
            is Codecs.IdOr<*> -> raw.value as? Map<*, *>
            is Map<*, *> -> raw
            else -> null
        } ?: return InstrumentInfo(null, 7.0f, 256.0f)
        val sound = ItemData.sound(map["sound_event"], registries)
        val duration = (map["use_duration"] as? Number)?.toFloat() ?: 7.0f
        val range = (map["range"] as? Number)?.toFloat() ?: 256.0f
        return InstrumentInfo(sound, duration, range)
    }

    fun goatHornDuration(stack: ItemStack, registries: Registries? = null): Int {
        val info = instrumentInfo(stack, registries) ?: return 0
        return InstrumentUse.of(info.useDurationSeconds, info.range).ticks
    }

    fun useGoatHorn(callbacks: ItemUseCallbacks, hand: Hands, stack: ItemStack): ItemUseOutcome {
        val info = instrumentInfo(stack, callbacks.registries) ?: return ItemUseOutcome.FAIL
        val use = InstrumentUse.of(info.useDurationSeconds, info.range)
        callbacks.state.start(hand, stack, use.ticks)
        info.sound?.let { sound ->
            callbacks.playPlayerBoundSound(sound, use.volume, use.pitch, SoundCategories.RECORD)
        }
        if (info.useDurationSeconds > 0.0f) {
            callbacks.addCooldown(ItemData.useCooldown(stack)?.group ?: stack.item.identifier, use.cooldown)
        }
        return ItemUseOutcome.consume(stack)
    }

    /** Statement 23: mace smash bonus damage (client skips enchantment fall bonus). */
    fun maceSmashBonus(fallDistance: Float, isFallFlying: Boolean): Float {
        if (isFallFlying || fallDistance <= 1.5f) return 0.0f
        return when {
            fallDistance <= 3.0f -> 4.0f * fallDistance
            fallDistance <= 8.0f -> 12.0f + 2.0f * (fallDistance - 3.0f)
            else -> 22.0f + (fallDistance - 8.0f)
        }
    }

    /** Statement 24: kinetic weapon entity_event id 2 hit feedback throttle (> 10 ticks from initial -2147483648). */
    fun shouldPlayKineticHitFeedback(gameTime: Long, lastKineticHitTime: Long): Boolean =
        gameTime - lastKineticHitTime > 10L

    /** Statement 25: bundle tick check (r = 200, then r < 190 and r % 2 == 0). */
    fun isBundleDropTick(remainingTicks: Int): Boolean =
        remainingTicks == 200 || (remainingTicks < 190 && remainingTicks % 2 == 0)

    /** Statement 25: bundle per-tick drop prediction. Returns updated stack if a stack was removed, null if nothing removed. */
    fun tickBundle(
        stack: ItemStack,
        remainingTicks: Int,
        selectedIndex: Int,
        levelRandom: Random,
        playRemoveSound: (ResourceLocation, Float, Float) -> Unit,
        swingMainHandDefault: () -> Unit,
    ): ItemStack? {
        if (!isBundleDropTick(remainingTicks)) return null
        val contents = ItemData.templates(stack, "minecraft:bundle_contents")
        if (contents.isEmpty()) return null
        val removeIdx = if (selectedIndex in contents.indices) selectedIndex else 0
        val updated = contents.toMutableList().apply { removeAt(removeIdx) }

        val pitch = 0.8f + 0.4f * levelRandom.nextFloat()
        playRemoveSound(BUNDLE_REMOVE_ONE, 0.8f, pitch)
        swingMainHandDefault()
        levelRandom.nextFloat()

        val newAdded = stack.components.added.toMutableMap()
        newAdded[minecraft("bundle_contents")] = updated
        return stack.copy(components = stack.components.copy(added = newAdded))
    }

    /** Statement 26: fishing rod air use prediction. */
    fun useFishingRod(levelRandom: Random): ItemUseOutcome {
        levelRandom.nextFloat()
        return ItemUseOutcome.success()
    }

    /** Statement 27: throwable air use prediction (snowball, ender pearl, wind charge, ice ball, egg, exp bottle, splash/lingering potion). */
    fun useThrowable(callbacks: ItemUseCallbacks, hand: Hands, stack: ItemStack, levelRandom: Random): ItemUseOutcome {
        if (stack.item.identifier.path !in THROWABLES) return ItemUseOutcome.PASS
        levelRandom.nextFloat()
        val preCount = stack.count
        val shrunk = if (callbacks.infiniteMaterials) stack else stack.with(count = stack.count - 1)
        val finalStack = ItemUseLifecycle.applyPostUseEffects(callbacks, stack, preCount, shrunk)
        callbacks.setHandStack(hand, finalStack)
        return ItemUseOutcome.success(finalStack)
    }

    /** Statement 27: ender eye air use (starts use with r = 0, returns SERVER_SUCCESS) when ray does not hit end_portal_frame. */
    fun useEnderEyeAir(callbacks: ItemUseCallbacks, hand: Hands, stack: ItemStack, hitsEndPortalFrame: Boolean): ItemUseOutcome {
        if (hitsEndPortalFrame) return ItemUseOutcome.PASS
        callbacks.state.start(hand, stack, 0)
        return ItemUseOutcome.serverSuccess(stack)
    }

    /** Statement 15: water potion on non-bottom face of mud-convertible block. */
    fun isWaterPotionWithoutCustomEffects(stack: ItemStack, registries: Registries? = null): Boolean {
        val path = stack.item.identifier.path
        if (path != "potion" && path != "splash_potion" && path != "lingering_potion") return false
        val contents = ItemData[stack, "minecraft:potion_contents"] as? Map<*, *> ?: return false
        val customEffects = contents["custom_effects"] as? List<*>
        if (!customEffects.isNullOrEmpty()) return false
        val potion = contents["potion"] ?: contents["potion_id"]
        return when (potion) {
            is String -> potion == "minecraft:water" || potion == "water"
            is Number -> potion.toInt() == 0 // minecraft:water is id 0 in vanilla potion registry
            else -> false
        }
    }

    /** Statement 29.5: compass on lodestone local prediction. */
    fun useCompassOnLodestone(
        stack: ItemStack,
        dimension: ResourceLocation,
        position: BlockPosition,
        infiniteMaterials: Boolean,
        inventory: LocalInventoryOps,
        swingMainHandDefault: () -> Unit,
    ): ItemStack? {
        val tracker = linkedMapOf<String, Any?>(
            "has_global_position" to true,
            "dimension" to dimension.toString(),
            "position" to CheckSet.pack(position.x, position.y, position.z),
            "tracked" to true,
        )
        val lockedComponents = stack.components.copy(
            added = stack.components.added + (minecraft("lodestone_tracker") to tracker),
            removed = stack.components.removed - minecraft("lodestone_tracker"),
        )
        if (stack.count == 1 && !infiniteMaterials) {
            return stack.copy(components = lockedComponents)
        }
        val singleLocked = stack.copy(count = 1, components = lockedComponents)
        if (!inventory.insert(singleLocked, infiniteMaterials)) {
            ItemBehaviorHelpers.localDrop(singleLocked, swingMainHandDefault)
        }
        return if (infiniteMaterials) stack else stack.with(count = stack.count - 1)
    }

    /** Statement 29.7: offhand `blocks_attacks` suppresses main-hand `block_transformer` unless sneaking. */
    fun isBlockTransformerSuppressed(hand: Hands, offhandStack: ItemStack?, sneaking: Boolean): Boolean =
        hand == Hands.MAIN && !sneaking && ItemData.blocksAttacks(offhandStack) != null

    /** Statement 29a.1: empty map air use -> SUCCESS, no local change. */
    fun useEmptyMap(): ItemUseOutcome = ItemUseOutcome.success()

    /** Statement 29a.2: boat/raft air use check. */
    fun useBoatAir(
        stack: ItemStack,
        hitPoint: Vec3d?,
        eyeInsidePickableEntity: Boolean,
        isBoatEntityType: Boolean,
        boatBoxCollides: Boolean,
    ): ItemUseOutcome {
        if (hitPoint == null) return ItemUseOutcome.PASS
        if (eyeInsidePickableEntity) return ItemUseOutcome.PASS
        if (!isBoatEntityType) return ItemUseOutcome.FAIL
        if (boatBoxCollides) return ItemUseOutcome.FAIL
        return ItemUseOutcome.success(stack)
    }

    /** Statement 29a.3: armor stand block use. */
    fun useArmorStandOnBlock(
        stack: ItemStack,
        face: Directions,
        obstructed: Boolean,
    ): ItemUseOutcome {
        if (face == Directions.DOWN) return ItemUseOutcome.FAIL
        if (obstructed) return ItemUseOutcome.FAIL
        return ItemUseOutcome.success(stack.with(count = stack.count - 1))
    }

    /** Statement 29a.4: minecart block use. */
    fun useMinecartOnBlock(
        stack: ItemStack,
        clickedIsRail: Boolean,
        isMinecartEntityType: Boolean,
        experimentalOverlap: Boolean = false,
    ): ItemUseOutcome {
        if (!clickedIsRail) return ItemUseOutcome.FAIL
        if (!isMinecartEntityType) return ItemUseOutcome.FAIL
        if (experimentalOverlap) return ItemUseOutcome.FAIL
        return ItemUseOutcome.success(stack.with(count = stack.count - 1))
    }

    /** Statement 29a.4: minecart spawn position on rail block. */
    fun minecartSpawnPosition(railPosition: BlockPosition, ascending: Boolean): Vec3d =
        Vec3d(railPosition.x + 0.5, railPosition.y + 0.0625 + if (ascending) 0.5 else 0.0, railPosition.z + 0.5)

    /** Statement 29a.5: end crystal clearance box `(x, y + 1, z)` to `(x + 1, y + 3, z + 1)`. */
    fun endCrystalClearanceBox(clickedPosition: BlockPosition): AABB =
        AABB(
            clickedPosition.x.toDouble(),
            (clickedPosition.y + 1).toDouble(),
            clickedPosition.z.toDouble(),
            (clickedPosition.x + 1).toDouble(),
            (clickedPosition.y + 3).toDouble(),
            (clickedPosition.z + 1).toDouble(),
        )

    /** Statement 29a.5: end crystal block use. */
    fun useEndCrystalOnBlock(
        stack: ItemStack,
        clickedBlockPath: String,
        aboveIsAir: Boolean,
        entityInClearanceBox: Boolean,
    ): ItemUseOutcome {
        if (clickedBlockPath != "obsidian" && clickedBlockPath != "bedrock") return ItemUseOutcome.FAIL
        if (!aboveIsAir) return ItemUseOutcome.FAIL
        if (entityInClearanceBox) return ItemUseOutcome.FAIL
        return ItemUseOutcome.success(stack.with(count = stack.count - 1))
    }

    /** Statement 29a.6: knowledge book air use consumes 1 first (unless infinite materials), then checks `minecraft:recipes`. */
    fun useKnowledgeBookAir(stack: ItemStack, infiniteMaterials: Boolean): ItemUseOutcome {
        val after = if (infiniteMaterials) stack else stack.with(count = stack.count - 1)
        val recipes = ItemData[stack, "minecraft:recipes"] as? List<*>
        return if (recipes.isNullOrEmpty()) {
            ItemUseOutcome(UseResultKind.FAIL, after)
        } else {
            ItemUseOutcome.success(after)
        }
    }

    /** Painting / item_frame / glow_item_frame block use; [mayUseItemAt] and [canBePlaced] run after the face and height checks pass. */
    fun useHangingEntityOnBlock(
        stack: ItemStack,
        adjacent: BlockPosition,
        face: Directions,
        minY: Int,
        maxY: Int,
        mayUseItemAt: () -> Boolean,
        canBePlaced: () -> Boolean,
    ): ItemUseOutcome {
        val path = stack.item.identifier.path
        if (path == "painting") {
            if (face == Directions.UP || face == Directions.DOWN) return ItemUseOutcome.FAIL
        } else {
            if (adjacent.y < minY || adjacent.y > maxY) return ItemUseOutcome.FAIL
        }
        if (!mayUseItemAt()) return ItemUseOutcome.FAIL
        return if (canBePlaced()) ItemUseOutcome.success(stack.with(count = stack.count - 1)) else ItemUseOutcome.consume(stack)
    }

    /**
     * entity/types, Entities whose box is not built from the size: the box of a hanging entity at [at] facing [facing],
     * a painting of [width] × [height] blocks, or a frame (0.75 wide whatever it holds) when [width] is null.
     */
    fun hangingBox(at: BlockPosition, facing: Directions, width: Int? = null, height: Int = 1): AABB {
        val vector = facing.vectord
        var x = at.x + 0.5 - vector.x * 0.46875
        var y = at.y + 0.5 - vector.y * 0.46875
        var z = at.z + 0.5 - vector.z * 0.46875
        val along = width?.toDouble() ?: 0.75
        val up = if (width == null) 0.75 else height.toDouble()
        if (width != null && width % 2 == 0) {
            val side = when (facing) {
                Directions.NORTH -> Directions.WEST
                Directions.EAST -> Directions.NORTH
                Directions.SOUTH -> Directions.EAST
                else -> Directions.SOUTH
            }.vectord
            x += side.x * 0.5
            z += side.z * 0.5
        }
        if (width != null && height % 2 == 0) y += 0.5
        val thickness = 0.0625 / 2.0
        return when (facing.axis) {
            Axes.X -> AABB(x - thickness, y - up / 2.0, z - along / 2.0, x + thickness, y + up / 2.0, z + along / 2.0)
            Axes.Z -> AABB(x - along / 2.0, y - up / 2.0, z - thickness, x + along / 2.0, y + up / 2.0, z + thickness)
            Axes.Y -> AABB(x - along / 2.0, y - thickness, z - up / 2.0, x + along / 2.0, y + thickness, z + up / 2.0)
        }
    }

    /** Statement 29a.8: the blocks that must support a painting with [box] facing [facing]. */
    fun paintingSupport(box: AABB, facing: Directions): List<BlockPosition> {
        val vector = facing.vectord
        val moved = (box + Vec3d(-vector.x * 0.5, -vector.y * 0.5, -vector.z * 0.5)).shrink(1.0E-7)
        val min = BlockPosition(floor(moved.min.x).toInt(), floor(moved.min.y).toInt(), floor(moved.min.z).toInt())
        val max = BlockPosition(floor(moved.max.x).toInt(), floor(moved.max.y).toInt(), floor(moved.max.z).toInt())
        return (min.x..max.x).flatMap { x -> (min.y..max.y).flatMap { y -> (min.z..max.z).map { z -> BlockPosition(x, y, z) } } }
    }

    /** Statement 29a.10: debug stick block use. */
    fun useDebugStickOnBlock(): ItemUseOutcome = ItemUseOutcome.success()

    /** Statement 29a.11: lily pad / frogspawn air use moves block hit up by 1 for block-item placement. */
    fun waterSurfacePlacementTarget(hit: BucketBehavior.BlockHit): BucketBehavior.BlockHit =
        BucketBehavior.BlockHit(hit.position + Directions.UP, hit.face)

    /** Statement 29b: living-entity interaction by item (when entity's own interaction did not succeed). */
    fun interactLivingEntity(
        stack: ItemStack,
        targetType: ResourceLocation,
        targetAlive: Boolean,
        targetCanUseSlot: (EquipmentSlots) -> Boolean,
        targetSlotEmpty: (EquipmentSlots) -> Boolean,
        registries: Registries? = null,
        tags: TagManager? = null,
    ): ItemUseOutcome {
        val equippable = ItemData.equippable(stack)
        if (equippable != null && equippable.equipOnInteract) {
            if (targetAlive &&
                targetCanUseSlot(equippable.slot) &&
                targetSlotEmpty(equippable.slot) &&
                isEntityAllowed(equippable.allowedEntities, targetType, registries, tags)
            ) {
                return ItemUseOutcome.success(stack)
            }
        }

        if (stack.item.identifier.path == "name_tag") {
            return if (ItemData.has(stack, "minecraft:custom_name") && targetType != PLAYER_ENTITY) {
                ItemUseOutcome.success(stack)
            } else {
                ItemUseOutcome.PASS
            }
        }

        return ItemUseOutcome.PASS
    }

    fun isEntityAllowed(allowed: Any?, targetType: ResourceLocation, registries: Registries?, tags: TagManager?): Boolean {
        if (allowed == null) return true
        return when (allowed) {
            is Codecs.IdSet -> {
                val tag = allowed.tag
                if (tag != null) {
                    val key = ResourceLocation.of(tag.removePrefix("#"))
                    tags?.get(MinecraftTagTypes.ENTITY_TYPE)?.get(key)?.any { it.identifier == targetType } == true
                } else {
                    val ids = allowed.ids ?: return false
                    val id = registries?.entityType?.get(targetType)?.let { registries.entityType.getId(it) }
                    id != null && id in ids
                }
            }

            is String -> {
                if (allowed.startsWith("#")) {
                    val key = ResourceLocation.of(allowed.removePrefix("#"))
                    tags?.get(MinecraftTagTypes.ENTITY_TYPE)?.get(key)?.any { it.identifier == targetType } == true
                } else {
                    ResourceLocation.of(allowed) == targetType
                }
            }

            is List<*> -> allowed.any { it != null && isEntityAllowed(it, targetType, registries, tags) }
            else -> true
        }
    }

    /** Statement 29.6 & 29.8 & 29.9 sound ids for reuse. */
    val SOUND_BOTTLE_FILL: ResourceLocation get() = BOTTLE_FILL
    val SOUND_HONEYCOMB_WAX_ON: ResourceLocation get() = HONEYCOMB_WAX_ON
    val SOUND_GROWING_PLANT_CROP: ResourceLocation get() = GROWING_PLANT_CROP
}
