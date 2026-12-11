/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.interaction.use

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.TargetHandler
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.properties.ReplaceableBlock
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BucketBehavior
import org.libreblock.data.registries.item.behavior.ConsumeParticle
import org.libreblock.data.registries.item.behavior.ItemBehaviorHelpers
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.item.behavior.ItemUseCallbacks
import org.libreblock.data.registries.item.behavior.ItemUseLifecycle
import org.libreblock.data.registries.item.behavior.ItemUseOutcome
import org.libreblock.data.registries.item.behavior.LocalStatusEffect
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.item.behavior.PlayerInventoryOps
import org.libreblock.data.registries.item.behavior.UseResultKind
import org.libreblock.data.registries.item.handler.ItemInteractBlockHandler
import org.libreblock.data.registries.item.items.block.PlaceableItem
import org.libreblock.data.registries.item.items.tool.InteractingToolItem
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionMath
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.protocol.network.session.play.tick.Ticks
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.tags.MinecraftTagTypes

/** Per-item client predictions of item/client-behavior (statements 10 to 29b) and the context [ItemUseLifecycle] runs in. */
class ItemUsePredictions(private val use: UseHandler) {
    private val session = use.session
    private val player get() = session.player
    private val state get() = player.itemUse
    private val targets get() = use.interactions.camera.target

    val callbacks: ItemUseCallbacks = object : ItemUseCallbacks {
        override val state get() = player.itemUse
        override val invulnerable get() = player.abilities.invulnerable
        override val infiniteMaterials get() = player.abilities.infiniteMaterials
        override val foodLevel get() = player.healthCondition.hunger
        override val saturation get() = player.healthCondition.saturation
        override val eyePosition get() = targets.eye(player)
        override val pitch get() = player.physics.rotation.pitch
        override val yaw get() = player.physics.rotation.yaw
        override val playerRandom get() = player.random
        override val inventory get() = PlayerInventoryOps(player.items.inventory)
        override val registries get() = session.registries
        override val tags get() = session.tags

        override fun getHandStack(hand: Hands) = player.items.inventory[hand]
        override fun setHandStack(hand: Hands, stack: ItemStack?) {
            player.items.inventory[hand] = stack
        }

        override fun getEquipment(slot: EquipmentSlots) = if (slot == EquipmentSlots.BODY || slot == EquipmentSlots.SADDLE) null else player.items.inventory[slot]
        override fun setEquipment(slot: EquipmentSlots, stack: ItemStack?) {
            if (slot != EquipmentSlots.BODY && slot != EquipmentSlots.SADDLE) player.items.inventory[slot] = stack
        }

        override fun swingMainHandDefault() = swingMainHand()

        override fun playPlayerSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories) {
            ItemBehaviorHelpers.playPlayerSound(session.world.audio, player.physics.position, sound, volume, pitch, category)
        }

        override fun spawnConsumeParticle(particle: ConsumeParticle) {
            val type = session.registries.particleType[ITEM_PARTICLE] ?: return
            val template = ItemStackTemplate(session.registries.item.getId(particle.stack.item), particle.stack.count, particle.stack.components)
            LevelEventHandler.insert(session, type, particle.position, MVec3d(particle.velocity.x, particle.velocity.y, particle.velocity.z), ItemParticleData(template, particle.stack, type))
        }

        override fun updateFood(food: Int, saturation: Float) {
            player.healthCondition = player.healthCondition.copy(hunger = food, saturation = saturation)
        }

        override fun addEffect(effect: LocalStatusEffect) {
            val type = session.registries.statusEffect[effect.effectId] ?: return
            player.effects += StatusEffectInstance(type, effect.amplifier, Ticks(effect.duration), effect.ambient, effect.showIcon, effect.visible)
        }

        override fun addCooldown(group: ResourceLocation, ticks: Int) {
            player.items.cooldown[group] = ticks
        }

        override fun resolveTemplate(template: ItemData.Template): ItemStack? {
            val item = when (val id = template.item) {
                is Number -> session.registries.item.getOrNull(id.toInt())
                is String -> session.registries.item[ResourceLocation.of(id)]
                is ResourceLocation -> session.registries.item[id]
                else -> null
            } ?: return null
            return ItemStack(item, template.count, components = template.components)
        }

        override fun syncCarriedSlot() = use.interactions.hotbar.sync()

        override fun sendReleaseUsePacket() {
            session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.RELEASE_ITEM, sequence = 0))
        }

        override fun sendCancelUsePacket() {
            session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.CANCEL_ITEM_USE, sequence = 0))
        }
    }

    /** Statement 1a: the local drop's default main-hand swing, without a packet. */
    fun swingMainHand() {
        player.startSwing(Hands.MAIN)
        player.swingHand(Hands.MAIN)
    }

    fun tick() = ItemUseLifecycle.tick(callbacks) { stack, remaining -> onUseTick(stack, remaining) }

    fun release() = ItemUseLifecycle.release(callbacks, ::onRelease, PerItemPredictions::useOnRelease, ::onUseTick)

    fun complete() = ItemUseLifecycle.completeFromServer(callbacks, ::onFinish, ::onRelease, PerItemPredictions::useOnRelease, ::onUseTick)

    fun cancel() = ItemUseLifecycle.cancelOnPause(callbacks)

    /** Air item use (statements 10, 14 to 29a). */
    fun useItem(hand: Hands, stack: ItemStack): ItemUseOutcome {
        val path = stack.item.identifier.path
        return when {
            path == "bow" -> if (!hasAmmo(allowRockets = false)) ItemUseOutcome.FAIL else start(hand, stack, 72000)
            path == "crossbow" -> when {
                ItemData.templates(stack, "minecraft:charged_projectiles").isNotEmpty() -> ItemUseOutcome.consume(stack)
                hasAmmo(allowRockets = true) -> start(hand, stack, 72000)
                else -> ItemUseOutcome.FAIL
            }

            path == "trident" -> {
                val riptide = PerItemPredictions.riptideSpinStrength(stack, session.registries)
                if (PerItemPredictions.nextDamageBreaks(stack) || (riptide > 0.0f && !inWaterOrRain())) ItemUseOutcome.FAIL else start(hand, stack, 72000)
            }

            path == "spyglass" -> PerItemPredictions.startSpyglass(callbacks, hand, stack)
            path == "brush" -> ItemUseOutcome.PASS
            path == "goat_horn" -> PerItemPredictions.useGoatHorn(callbacks, hand, stack)
            PerItemPredictions.isBundle(path) -> {
                state.start(hand, stack, 200)
                ItemUseOutcome.success(stack)
            }

            path == "fishing_rod" -> PerItemPredictions.useFishingRod(session.world.random)
            path == "ender_eye" -> {
                val hit = targets.fluidRay(TargetHandler.FluidModes.NONE) as? BlockTarget
                PerItemPredictions.useEnderEyeAir(callbacks, hand, stack, hit?.state?.block?.identifier == END_PORTAL_FRAME)
            }

            path == "map" -> PerItemPredictions.useEmptyMap()
            path == "lily_pad" || path == "frogspawn" -> placeOnSurface(hand, stack)
            path == "glass_bottle" -> fillBottle(hand, stack)
            PerItemPredictions.isBoatOrRaft(path) -> useBoat(stack)
            path == "knowledge_book" -> PerItemPredictions.useKnowledgeBookAir(stack, player.abilities.infiniteMaterials).also { player.items.inventory[hand] = it.stack }
            path == "firework_rocket" -> if (player.isFlyingWithElytra) ItemUseOutcome.success(stack) else ItemUseOutcome.PASS
            path == "carrot_on_a_stick" || path == "warped_fungus_on_a_stick" -> ItemUseOutcome.PASS
            BucketBehavior.isFluidOrMobBucket(path) -> BucketBehavior.useAir(stack, bucketWorld).also { if (it.kind.consumesAction && it.stack !== stack) player.items.inventory[hand] = it.stack }
            else -> {
                val throwable = PerItemPredictions.useThrowable(callbacks, hand, stack, session.world.random)
                if (throwable.kind != UseResultKind.PASS) throwable else ItemUseLifecycle.defaultItemUse(callbacks, hand, stack) { PerItemPredictions.useDuration(it, session.registries) }
            }
        }
    }

    private fun start(hand: Hands, stack: ItemStack, duration: Int): ItemUseOutcome {
        state.start(hand, stack, duration)
        return ItemUseOutcome.consume(stack)
    }

    /** Block use of the held item (statements 15, 21, 27 to 29a); [ItemInteractBlockHandler] items keep their own rules. */
    fun useOn(target: BlockTarget, hand: Hands, stack: ItemStack): UseHandler.Results {
        val item = stack.item
        val path = item.identifier.path
        val block = target.state.block.identifier
        when {
            path == "brush" -> return if (state.start(hand, stack, 200)) UseHandler.Results.SUCCESS_NO_SWING else UseHandler.Results.PASS
            path == "lead" || path == "lily_pad" || path == "frogspawn" -> return UseHandler.Results.PASS
            path == "debug_stick" -> return UseHandler.Results.SUCCESS
            path == "ender_eye" && block == END_PORTAL_FRAME -> return UseHandler.Results.SUCCESS
            path == "firework_rocket" -> return if (player.isFlyingWithElytra) UseHandler.Results.PASS else UseHandler.Results.SUCCESS
        }
        placeEntity(target, stack, hand, path)?.let { return it }
        if (item is InteractingToolItem && PerItemPredictions.isBlockTransformerSuppressed(hand, player.items.inventory[Hands.OFF], player.isSneaking)) return UseHandler.Results.PASS
        if (path == "compass" && block == LODESTONE) {
            player.items.inventory[hand] = PerItemPredictions.useCompassOnLodestone(stack, session.world.name ?: OVERWORLD, target.blockPosition, player.abilities.infiniteMaterials, PlayerInventoryOps(player.items.inventory), ::swingMainHand)
            return UseHandler.Results.SUCCESS
        }
        if (PerItemPredictions.isWaterPotionWithoutCustomEffects(stack, session.registries) && target.direction != Directions.DOWN && session.tags.isIn(MinecraftTagTypes.BLOCK, CONVERTIBLE_TO_MUD, target.state.block)) {
            session.registries.block[MUD]?.states?.default?.let { session.world[target.blockPosition] = it }
            if (!player.abilities.infiniteMaterials) {
                val shrunk = stack.with(count = stack.count - 1)
                player.items.inventory[hand] = if (shrunk == null && path == "potion") session.registries.item[GLASS_BOTTLE]?.let { ItemStack(it, 1) } else shrunk
            }
            return UseHandler.Results.SUCCESS
        }
        if (item !is ItemInteractBlockHandler) return UseHandler.Results.PASS
        val result = when (item.interactBlock(player, target, hand, stack)) {
            InteractionResults.SUCCESS -> UseHandler.Results.SUCCESS
            InteractionResults.IGNORED -> UseHandler.Results.PASS
            else -> UseHandler.Results.FAIL
        }
        if (path == "powder_snow_bucket" && result == UseHandler.Results.SUCCESS && !player.abilities.infiniteMaterials) {
            player.items.inventory[hand] = session.registries.item[BUCKET]?.let { ItemStack(it, 1) }
        }
        return result
    }

    /** Statement 29b. */
    fun interact(target: LivingEntity, stack: ItemStack): Boolean {
        val outcome = PerItemPredictions.interactLivingEntity(
            stack = stack,
            targetType = target.type.identifier,
            targetAlive = target.health > 0.0,
            targetCanUseSlot = { it in EquipmentSlots.VALUES },
            targetSlotEmpty = { target.equipment[it] == null },
            registries = session.registries,
            tags = session.tags,
        )
        return outcome.kind == UseResultKind.SUCCESS
    }

    private fun placeEntity(target: BlockTarget, stack: ItemStack, hand: Hands, path: String): UseHandler.Results? {
        val world = session.world
        val position = target.blockPosition
        val outcome = when {
            path == "end_crystal" -> PerItemPredictions.useEndCrystalOnBlock(stack, target.state.block.identifier.path, world[position + Directions.UP] == null, isEntityIn(PerItemPredictions.endCrystalClearanceBox(position)))
            path == "armor_stand" -> {
                val at = if (target.state.block is ReplaceableBlock) position else position + target.direction
                val size = session.registries.entityType[ARMOR_STAND]
                val half = (size?.width ?: 0.5f) / 2.0
                val box = AABB(at.x + 0.5 - half, at.y.toDouble(), at.z + 0.5 - half, at.x + 0.5 + half, at.y + (size?.height ?: 1.975f).toDouble(), at.z + 0.5 + half)
                PerItemPredictions.useArmorStandOnBlock(stack, target.direction, !world.isSpaceEmpty(aabb = box) || isEntityIn(box))
            }

            PerItemPredictions.isMinecart(path) -> PerItemPredictions.useMinecartOnBlock(stack, session.tags.isIn(MinecraftTagTypes.BLOCK, RAILS, target.state.block), ItemData.entityType(stack, session.registries)?.path?.endsWith("minecart") == true)
            PerItemPredictions.isSpawnEgg(path) -> {
                val type = ItemData.entityType(stack, session.registries)
                val peaceful = world.difficulty?.difficulty == Difficulties.PEACEFUL
                if (type == null || peaceful && type.path in ItemTooltipGenerator.DEFAULT_HOSTILE_ENTITIES) ItemUseOutcome.FAIL else ItemUseOutcome.success(stack)
            }

            else -> return null
        }
        if (outcome.stack !== stack && !player.abilities.infiniteMaterials) player.items.inventory[hand] = outcome.stack
        return if (outcome.kind == UseResultKind.FAIL) UseHandler.Results.FAIL else UseHandler.Results.SUCCESS
    }

    private fun isEntityIn(box: AABB) = session.world.entities.any { entity -> (entity !is PlayerEntity || entity.gamemode != Gamemodes.SPECTATOR) && entity.physics.aabb?.intersects(box) == true }

    private fun inWaterOrRain() = player.physics.submersion[WaterFluid] > 0.0 || session.world.weather.rain > 0.0f

    private fun onUseTick(stack: ItemStack, remaining: Int) {
        val path = stack.item.identifier.path
        when {
            path == "crossbow" -> Unit
            path == "brush" -> tickBrush(remaining)
            PerItemPredictions.isBundle(path) -> PerItemPredictions.tickBundle(
                stack = stack,
                remainingTicks = remaining,
                selectedIndex = -1,
                levelRandom = session.world.random,
                playRemoveSound = { sound, volume, pitch -> callbacks.playPlayerSound(sound, volume, pitch) },
                swingMainHandDefault = ::swingMainHand,
            )?.let { player.items.inventory[state.hand] = it }

            else -> ItemUseLifecycle.defaultUseTick(callbacks, stack, remaining)
        }
    }

    /** Statement 21. */
    private fun tickBrush(remaining: Int) {
        val range = player.attributes[MinecraftAttributes.BLOCK_INTERACTION_RANGE]
        val rotation = player.physics.rotation
        val target = targets.defaultRay(player, targets.eye(player), InteractionMath.view(rotation.pitch, rotation.yaw), range, range)
        if (remaining < 0 || target !is BlockTarget) return ItemUseLifecycle.localRelease(callbacks)
        if (!PerItemPredictions.isBrushStrokeTick(remaining)) return
        val particles = PerItemPredictions.brushDustParticles(target.position, target.direction, state.hand, player.mainArm, rotation.pitch, rotation.yaw, session.world.random)
        session.registries.particleType[BLOCK_PARTICLE]?.let { type ->
            val data = BlockParticleData(target.state, type)
            for (particle in particles) LevelEventHandler.insert(session, type, particle.position, MVec3d(particle.velocity.x, particle.velocity.y, particle.velocity.z), data)
        }
        session.world.audio?.play(PerItemPredictions.brushSoundForBlock(target.state.block.identifier.path), target.blockPosition, 1.0f, 1.0f, SoundCategories.BLOCK)
    }

    private fun onRelease(stack: ItemStack, remaining: Int): Boolean = when (stack.item.identifier.path) {
        "bow" -> PerItemPredictions.releaseBow(72000 - remaining, hasAmmo(allowRockets = false), session.world.random)
        "crossbow" -> PerItemPredictions.releaseCrossbow(stack, remaining, session.registries)
        "trident" -> releaseTrident(stack, remaining)
        "spyglass" -> {
            PerItemPredictions.stopSpyglass(callbacks)
            false
        }

        else -> false
    }

    /** Statement 18: the local riptide launch. */
    private fun releaseTrident(stack: ItemStack, remaining: Int): Boolean {
        val launch = PerItemPredictions.releaseTrident(
            stack = stack,
            remainingTicks = remaining,
            riptideStrength = PerItemPredictions.riptideSpinStrength(stack, session.registries),
            inWaterOrRain = inWaterOrRain(),
            ridingVehicle = player.attachment.vehicle != null,
            onGround = player.physics.onGround,
            yaw = player.physics.rotation.yaw,
            pitch = player.physics.rotation.pitch,
        ) ?: return false
        player.physics.velocity.x += launch.velocityDelta.x
        player.physics.velocity.y += launch.velocityDelta.y
        player.physics.velocity.z += launch.velocityDelta.z
        player.autoSpinAttackTicks = launch.spinTicks
        player.autoSpinAttackDamage = launch.spinDamage
        if (launch.groundLiftY != 0.0) player.physics.forceMove(Vec3d(0.0, launch.groundLiftY, 0.0))
        return true
    }

    private fun onFinish(stack: ItemStack): ItemStack? {
        if (stack.item.identifier.path != "spyglass") return ItemUseLifecycle.finishConsumable(callbacks, stack)
        PerItemPredictions.stopSpyglass(callbacks)
        return stack
    }

    /** Statement 29a.11. */
    private fun placeOnSurface(hand: Hands, stack: ItemStack): ItemUseOutcome {
        val hit = targets.fluidRay(TargetHandler.FluidModes.SOURCE_ONLY) as? BlockTarget ?: return ItemUseLifecycle.defaultItemUse(callbacks, hand, stack) { PerItemPredictions.useDuration(it, session.registries) }
        val item = stack.item as? PlaceableItem ?: return ItemUseOutcome.PASS
        val above = hit.blockPosition + Directions.UP
        val state = session.world[above] ?: session.registries.block[AIR]?.states?.default ?: return ItemUseOutcome.PASS
        return when (item.place(player, BlockTarget(hit.position, hit.distance, hit.direction, state, null, above, hit.inside), hand, stack)) {
            InteractionResults.SUCCESS -> ItemUseOutcome.success(player.items.inventory[hand])
            InteractionResults.IGNORED -> ItemUseOutcome.PASS
            else -> ItemUseOutcome.FAIL
        }
    }

    /** Statement 29.6. */
    private fun fillBottle(hand: Hands, stack: ItemStack): ItemUseOutcome {
        val hit = targets.fluidRay(TargetHandler.FluidModes.SOURCE_ONLY) as? BlockTarget ?: return ItemUseOutcome.PASS
        if (hit.state.block.identifier != WATER) return ItemUseOutcome.PASS
        val potion = session.registries.item[POTION] ?: return ItemUseOutcome.PASS
        val water = ItemStack(potion, components = ItemComponents(added = mapOf(POTION_CONTENTS to mapOf("potion_id" to 0, "custom_color" to null, "custom_effects" to emptyList<Any>(), "custom_name" to null))))
        callbacks.playPlayerSound(BOTTLE_FILL, 1.0f, 1.0f)
        val result = ItemBehaviorHelpers.filledResult(stack, water, player.abilities.infiniteMaterials, callbacks.inventory, ::swingMainHand)
        player.items.inventory[hand] = result
        return ItemUseOutcome.success(result)
    }

    /** Statement 29a.2. */
    private fun useBoat(stack: ItemStack): ItemUseOutcome {
        val hit = (targets.fluidRay(TargetHandler.FluidModes.ANY) as? BlockTarget)?.position
        val eye = targets.eye(player)
        val eyeInside = session.world.entities.any { it !== player && (it !is PlayerEntity || it.gamemode != Gamemodes.SPECTATOR) && it.physics.aabb?.contains(eye) == true }
        val type = ItemData.entityType(stack, session.registries)?.let { session.registries.entityType[it] }
        val isBoat = type != null && (type.identifier.path.endsWith("boat") || type.identifier.path.endsWith("raft"))
        val collides = hit != null && type != null && !session.world.isSpaceEmpty(aabb = AABB(hit.x - type.width / 2.0, hit.y, hit.z - type.width / 2.0, hit.x + type.width / 2.0, hit.y + type.height, hit.z + type.width / 2.0))
        return PerItemPredictions.useBoatAir(stack, hit, eyeInside, isBoat, collides)
    }

    private fun hasAmmo(allowRockets: Boolean): Boolean {
        if (player.abilities.infiniteMaterials) return true
        val inventory = player.items.inventory
        fun isArrow(stack: ItemStack?): Boolean {
            if (stack == null) return false
            val path = stack.item.identifier.path
            return path == "arrow" || path == "spectral_arrow" || path == "tipped_arrow" || session.tags.isIn(MinecraftTagTypes.ITEM, ARROWS, stack.item)
        }

        fun isHandAmmo(stack: ItemStack?) = isArrow(stack) || (allowRockets && stack?.item?.identifier?.path == "firework_rocket")
        if (isHandAmmo(inventory[Hands.OFF]) || isHandAmmo(inventory[Hands.MAIN])) return true
        return (9..44).any { isArrow(inventory.items[it]) }
    }

    private val bucketWorld = object : BucketBehavior.WorldAccess {
        override val gamemode get() = player.gamemode
        override val infiniteMaterials get() = player.abilities.infiniteMaterials
        override val mayBuild get() = player.abilities.mayBuild
        override val sneaking get() = player.isSneaking
        override val minY get() = session.world.dimension.minY
        override val maxY get() = session.world.dimension.maxY
        override val levelRandom get() = session.world.random
        override val inventory get() = PlayerInventoryOps(player.items.inventory)

        override fun raycast(mode: BucketBehavior.RayFluidMode): BucketBehavior.BlockHit? {
            val hit = targets.fluidRay(if (mode == BucketBehavior.RayFluidMode.SOURCE_ONLY) TargetHandler.FluidModes.SOURCE_ONLY else TargetHandler.FluidModes.NONE) as? BlockTarget ?: return null
            return BucketBehavior.BlockHit(hit.blockPosition, hit.direction)
        }

        override fun blockAt(position: BlockPosition) = session.world[position]
        override fun isAir(state: BlockState?) = state == null || state.block.identifier in AIRS
        override fun isReplaceableByFluid(state: BlockState?) = state == null || state.block is ReplaceableBlock || BlockStateFlags.COLLISIONS !in state.flags
        override fun isWaterloggable(state: BlockState?) = state != null && BlockProperties.WATERLOGGED in state.properties
        override fun isWaterlogged(state: BlockState?) = state?.properties?.get(BlockProperties.WATERLOGGED) == true
        override fun fluidSourceLevel(state: BlockState?) = state?.properties?.get(BlockProperties.FLUID_LEVEL) as? Int
        override fun isWaterSource(state: BlockState?) = state?.block?.identifier == WATER && (fluidSourceLevel(state) ?: 0) == 0
        override fun isLavaSource(state: BlockState?) = state?.block?.identifier == LAVA && (fluidSourceLevel(state) ?: 0) == 0
        override fun isWaterEvaporating(position: BlockPosition) = session.world.environment.evaluate(EnvironmentAttributes.WATER_EVAPORATES, Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5))

        override fun setFluidSource(position: BlockPosition, content: BucketBehavior.FluidContent, flags: Int): Boolean {
            val state = session.registries.block[if (content == BucketBehavior.FluidContent.LAVA) LAVA else WATER]?.states?.default ?: return false
            val previous = session.world[position]
            session.world[position] = state
            return previous != state
        }

        override fun setAir(position: BlockPosition, flags: Int): Boolean {
            val previous = session.world[position]
            session.world[position] = null
            return previous != null
        }

        override fun setWaterlogged(position: BlockPosition, state: BlockState, waterlogged: Boolean, lit: Boolean?, flags: Int): Boolean {
            var next = state.withProperties(BlockProperties.WATERLOGGED to waterlogged)
            if (lit != null && BlockProperties.LIT in next.properties) next = next.withProperties(BlockProperties.LIT to lit)
            session.world[position] = next
            return next != state
        }

        override fun destroyUnsurvivable(position: BlockPosition, state: BlockState) {
            LevelEventHandler.handle(session, 2001, position, session.registries.blockState.getId(state), false)
            session.world[position] = null
        }

        override fun playSound(sound: ResourceLocation, position: Vec3d, category: SoundCategories, volume: Float, pitch: Float) {
            session.world.audio?.play(sound, position, volume, pitch, category)
        }

        override fun spawnParticle(particle: BucketBehavior.SpawnedParticle) {
            val type = session.registries.particleType[particle.type] ?: return
            LevelEventHandler.insert(session, type, particle.position, MVec3d(particle.velocity.x, particle.velocity.y, particle.velocity.z))
        }

        override fun createItem(id: ResourceLocation) = session.registries.item[id]?.let { ItemStack(it, 1) }
        override fun swingMainHandDefault() = swingMainHand()
        override fun mayUseItemAt(held: ItemStack, position: BlockPosition, face: Directions) = ItemBehaviorHelpers.mayUseItemAt(mayBuild, held, position, face, { session.world[it] }, session.registries, session.tags)
    }

    private companion object {
        val ITEM_PARTICLE = minecraft("item")
        val BLOCK_PARTICLE = minecraft("block")
        val END_PORTAL_FRAME = minecraft("end_portal_frame")
        val LODESTONE = minecraft("lodestone")
        val OVERWORLD = minecraft("overworld")
        val CONVERTIBLE_TO_MUD = minecraft("convertible_to_mud")
        val MUD = minecraft("mud")
        val GLASS_BOTTLE = minecraft("glass_bottle")
        val BUCKET = minecraft("bucket")
        val ARMOR_STAND = minecraft("armor_stand")
        val RAILS = minecraft("rails")
        val ARROWS = minecraft("arrows")
        val AIR = minecraft("air")
        val AIRS = setOf(AIR, minecraft("cave_air"), minecraft("void_air"))
        val WATER = minecraft("water")
        val LAVA = minecraft("lava")
        val POTION = minecraft("potion")
        val POTION_CONTENTS = minecraft("potion_contents")
        val BOTTLE_FILL = minecraft("item.bottle.fill")
    }
}
