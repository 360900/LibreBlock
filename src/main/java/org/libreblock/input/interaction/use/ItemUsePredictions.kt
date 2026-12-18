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
import org.libreblock.data.Axes
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityEffects.inRain
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Shapes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.behavior.BlockTransformerBehavior
import org.libreblock.data.registries.item.behavior.BoneMealBehavior
import org.libreblock.data.registries.item.behavior.BucketBehavior
import org.libreblock.data.registries.item.behavior.ConsumeParticle
import org.libreblock.data.registries.item.behavior.CushionPlacement
import org.libreblock.data.registries.item.behavior.HoneycombBehavior
import org.libreblock.data.registries.item.behavior.ItemBehaviorHelpers
import org.libreblock.data.registries.item.behavior.ItemData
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
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.input.interaction.breaking.DestroyReactions
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.isLegacySolid
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.InteractionMath
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.protocol.network.session.play.tick.Ticks
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.tags.MinecraftTagTypes
import java.util.Random
import kotlin.math.max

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
            ItemBehaviorHelpers.playPlayerSound(session.world.audio, player.physics.position, sound, volume, pitch, category, seed = session.world.soundSeeds.nextLong())
        }

        override fun playPlayerBoundSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories) {
            session.world.audio?.play(EntityFollowingSound(sound, category, volume, pitch, player, Random(session.world.soundSeeds.nextLong())))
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
            PerItemPredictions.isSpawnEgg(path) -> if (targets.fluidRay(TargetHandler.FluidModes.SOURCE_ONLY) is BlockTarget) useSpawnEgg(stack) else ItemUseOutcome.PASS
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
            path == "ender_eye" && block == END_PORTAL_FRAME && target.state[BlockProperties.PORTAL_FRAME_EYE] != true -> return UseHandler.Results.SUCCESS
            path == "firework_rocket" -> return if (player.isFlyingWithElytra) UseHandler.Results.PASS else UseHandler.Results.SUCCESS
            path == "cushion" || path.endsWith("_cushion") -> return placeCushion(target)
            path == "bone_meal" -> return if (BoneMealBehavior.use(level, target.blockPosition, target.direction)) UseHandler.Results.SUCCESS else UseHandler.Results.PASS
            path == "honeycomb" -> return wax(target, hand, stack)
            path == "shears" && trim(target) -> return UseHandler.Results.SUCCESS
        }
        placeEntity(target, stack, hand, path)?.let { return it }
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
        val records = BlockTransformerBehavior.records(stack, session.registries)
        if (item !is PlaceableItem && records != null) return transform(target, hand, stack, records)
        if (item !is ItemInteractBlockHandler) return UseHandler.Results.PASS
        val result = item.interactBlock(player, target, hand, stack).result
        if (result == UseHandler.Results.FAIL && records != null) {
            val transformed = transform(target, hand, stack, records)
            if (transformed == UseHandler.Results.SUCCESS) return transformed
        }
        if (path == "powder_snow_bucket" && result == UseHandler.Results.SUCCESS && !player.abilities.infiniteMaterials) {
            player.items.inventory[hand] = session.registries.item[BUCKET]?.let { ItemStack(it, 1) }
        }
        return result
    }

    /** Statement 29.7: the block is not changed locally. */
    private fun transform(target: BlockTarget, hand: Hands, stack: ItemStack, records: List<Map<*, *>>): UseHandler.Results {
        if (PerItemPredictions.isBlockTransformerSuppressed(hand, player.items.inventory[Hands.OFF], player.isSneaking)) return UseHandler.Results.PASS
        if ((stack.item as? InteractingToolItem)?.transforms(session) == false) return UseHandler.Results.FAIL
        val transform = BlockTransformerBehavior.match(records, target.direction, session.registries, session.tags, session.world.random) { BlockPredicates.test(it, level, target.blockPosition) } ?: return UseHandler.Results.PASS
        if (transform.consume && ItemData.maxStackSize(stack) > 1 && !player.abilities.infiniteMaterials) player.items.inventory[hand] = stack.with(count = stack.count - 1)
        SyncedData.sound(session.registries, transform.sound)?.let { session.world.audio?.play(it, target.blockPosition, 1.0f, 1.0f, SoundCategories.BLOCK, seed = session.world.soundSeeds.nextLong()) }
        transform.levelEvent?.let { event ->
            LevelEventHandler.handle(session, event, target.blockPosition, 0, false)
            if (transform.copperChest) BlockTransformerBehavior.connectedChest(target.blockPosition, target.state)?.let { LevelEventHandler.handle(session, event, it, 0, false) }
        }
        return UseHandler.Results.SUCCESS
    }

    /** Statement 29.8 with item/use-gaps 19 to 22. */
    private fun wax(target: BlockTarget, hand: Hands, stack: ItemStack): UseHandler.Results {
        val position = target.blockPosition
        val id = target.state.block.identifier
        if (id !in HoneycombBehavior.WAXABLE) return UseHandler.Results.PASS
        val waxed = session.registries.block[HoneycombBehavior.waxed(id)]?.states?.default?.copy(target.state) ?: return UseHandler.Results.PASS
        player.items.inventory[hand] = stack.with(count = stack.count - 1)
        session.world[position] = waxed
        LevelEventHandler.handle(session, WAX_ON, position, 0, false)
        session.world.audio?.play(HONEYCOMB_WAX_ON, position, 1.0f, 1.0f, SoundCategories.BLOCK, seed = session.world.soundSeeds.nextLong())
        if (id in HoneycombBehavior.COPPER_CHESTS) BlockTransformerBehavior.connectedChest(position, target.state)?.let {
            LevelEventHandler.handle(session, WAX_ON, it, 0, false)
            session.world.audio?.play(HONEYCOMB_WAX_ON, position, 1.0f, 1.0f, SoundCategories.BLOCK, seed = session.world.soundSeeds.nextLong())
        }
        return UseHandler.Results.SUCCESS
    }

    /** Statement 29.9 with item/use-gaps 24 and 25: whether the shears trimmed a growing plant head. */
    private fun trim(target: BlockTarget): Boolean {
        val state = target.state
        if (state.block.identifier !in HoneycombBehavior.PLANT_HEADS) return false
        val age = state.properties.keys.firstOrNull { it.name == "age" } ?: return false
        if (state[age] == HoneycombBehavior.MAX_AGE) return false
        session.world.audio?.play(GROWING_PLANT_CROP, target.blockPosition, 1.0f, 1.0f, SoundCategories.BLOCK, seed = session.world.soundSeeds.nextLong())
        session.world[target.blockPosition] = state.withProperties(age to HoneycombBehavior.MAX_AGE)
        return true
    }

    /**
     * item/use-gaps statement 23: the item-use reactions of copper chests, copper golem statues (a statue always has its block entity on the client, other/corrections-1 statements 15 and 16) and signs,
     * with the empty-hand path of the main hand; null when the block does not react. Doors, trapdoors and comparators react in [BlockReactions].
     */
    fun react(target: BlockTarget, hand: Hands, stack: ItemStack?): UseHandler.Results? {
        val id = target.state.block.identifier
        val position = target.blockPosition
        val axe = stack != null && session.tags.isIn(MinecraftTagTypes.ITEM, AXES, stack.item)
        return when {
            id in HoneycombBehavior.COPPER_CHESTS -> if (hand == Hands.MAIN) UseHandler.Results.SUCCESS else null
            id == COPPER_GOLEM_STATUE && axe -> if (PerItemPredictions.canSpawn(session.registries.entityType[COPPER_GOLEM], session.world.difficulty?.difficulty == Difficulties.PEACEFUL)) breakStatue(target) else null
            id in HoneycombBehavior.COPPER_GOLEM_STATUES -> if (stack?.item?.identifier == HONEYCOMB || axe) null else cyclePose(target)
            id in HoneycombBehavior.WAXED_COPPER_GOLEM_STATUES -> if (axe) null else cyclePose(target)
            id.namespace == "minecraft" && id.path.endsWith("_sign") -> sign(target, hand, stack, session.world.getBlockEntity(position) as? SignBlockEntity ?: return null)
            else -> null
        }
    }

    /** block/reactions-containers 48: an axe turns the statue back into a golem; the client only removes the block. */
    private fun breakStatue(target: BlockTarget): UseHandler.Results {
        session.world[target.blockPosition] = if (target.state.properties[BlockProperties.WATERLOGGED] == true) session.registries.block[WATER]?.states?.default else null
        return UseHandler.Results.SUCCESS
    }

    private fun cyclePose(target: BlockTarget): UseHandler.Results {
        target.state.properties.keys.firstOrNull { it.name == "copper_golem_pose" }?.let { session.world[target.blockPosition] = target.state.cycle(it) }
        return UseHandler.Results.SUCCESS
    }

    private fun sign(target: BlockTarget, hand: Hands, stack: ItemStack?, sign: SignBlockEntity): UseHandler.Results? {
        val path = target.state.block.identifier.path
        val item = stack?.item?.identifier
        if (hand == Hands.MAIN && item != null && item.namespace == "minecraft" && item.path.endsWith("_hanging_sign") && path.endsWith("_hanging_sign")) {
            val facing = target.state.properties.values.firstOrNull { it is Directions } as Directions?
            val skips = if (path.endsWith("_wall_hanging_sign")) facing == null || target.direction.axis != facing.axis else target.direction == Directions.DOWN
            if (skips && !(sign.waxed && (if (facesFront(target, facing)) sign.front else sign.back).text.any { it.clickable() })) return null
        }
        val applicator = item in HoneycombBehavior.SIGN_APPLICATORS
        return if (!sign.waxed && (!applicator || !player.abilities.mayBuild)) UseHandler.Results.SUCCESS_NO_SWING else UseHandler.Results.SUCCESS
    }

    /** block/reactions-containers 38. */
    private fun facesFront(target: BlockTarget, facing: Directions?): Boolean {
        val position = player.physics.position
        val rotation = target.state.properties.entries.firstOrNull { it.key.name == "rotation" }?.value as? Int
        val sign = ContainerReactions.signAngle(target.state.block.identifier.path, rotation, facing) ?: return true
        return ContainerReactions.facesFront(ContainerReactions.playerAngle(position.x - target.blockPosition.x - 0.5, position.z - target.blockPosition.z - 0.5), sign)
    }

    private fun ChatComponent.clickable(): Boolean = when (this) {
        is TextComponent -> clickEvent != null
        is BaseComponent -> parts.any { it.clickable() }
        else -> false
    }

    /** Statement 29.12 with entity/types (Placing a cushion): no local consumption or entity. */
    private fun placeCushion(target: BlockTarget): UseHandler.Results {
        val world = session.world
        val position = target.blockPosition
        var face = target.direction
        var click = target.position
        if (session.tags.isIn(MinecraftTagTypes.BLOCK, CUSHION_USES_COLLISION_SHAPE, target.state.block)) {
            val eye = targets.eye(player)
            val delta = click - eye
            val end = click + delta * (0.001 / delta.length())
            WorldIterator(AABB.BLOCK + position, world).getCollisionShape(position, target.state, null)?.let { TargetHandler.clip(it + position, eye, end) }?.let {
                face = it.face
                click = it.point
            }
        }
        if (face != Directions.UP) return UseHandler.Results.FAIL
        val type = session.registries.entityType[CUSHION] ?: return UseHandler.Results.FAIL
        val box = CushionPlacement.box(position.x + 0.5, click.y, position.z + 0.5, type.width, type.height)
        val fits = CushionPlacement.fits(
            box,
            outline = { at -> world[at]?.let { targets.outline(it, at) }?.let { shape -> boxes(shape).reduceOrNull { a, b -> a + b } } },
            collisions = { region -> ArrayList<AABB>().apply { WorldIterator(region, world).forEachCollision(null) { at, shape -> addAll(boxes(shape + at)) } } },
            suffocates = { at -> world[at]?.let { state -> BlockFlags.live(state, world.getBlockEntityOrNull(at))?.suffocates(session.tags, state.block) ?: (BlockStateFlags.FULL_COLLISION in state.flags) } == true },
        )
        return if (fits) UseHandler.Results.SUCCESS else UseHandler.Results.FAIL
    }

    private fun boxes(shape: Shape): List<AABB> = when (shape) {
        is AABB -> listOf(shape)
        is AABBList -> shape.aabbs.toList()
        else -> emptyList()
    }

    /** Statement 29b. */
    fun interact(target: LivingEntity, stack: ItemStack): Boolean {
        val outcome = PerItemPredictions.interactLivingEntity(
            stack = stack,
            targetType = target.type.identifier,
            targetAlive = target.isAlive,
            targetCanUseSlot = { VehicleEquipment.canUse(target, it) },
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
                val at = BlockPlacement.Context(position, target.direction, target.position, target.inside, null, stack, 0.0f, 0.0f, player.isSneaking).let { if (it.replaceable(target.state, true)) position else position + target.direction }
                val size = session.registries.entityType[ARMOR_STAND]
                val half = (size?.width ?: 0.5f) / 2.0
                val box = AABB(at.x + 0.5 - half, at.y.toDouble(), at.z + 0.5 - half, at.x + 0.5 + half, at.y + (size?.height ?: 1.975f).toDouble(), at.z + 0.5 + half)
                PerItemPredictions.useArmorStandOnBlock(stack, target.direction, !world.isSpaceEmpty(aabb = box) || isEntityIn(box))
            }

            PerItemPredictions.isMinecart(path) -> {
                val rail = target.state
                val type = ItemData.entityType(stack, session.registries)?.let { session.registries.entityType[it] }
                val minecart = type?.identifier?.path?.endsWith("minecart") == true
                val shape = rail.properties.entries.firstOrNull { it.key.name == "shape" }?.value
                val spawn = PerItemPredictions.minecartSpawnPosition(position, (shape as? Shapes)?.name?.startsWith("ASCENDING") == true)
                val feature = AbstractMinecart.MINECART_IMPROVEMENTS in session.features
                val overlap = feature && minecart && type != null && session.world.entities.any { entity ->
                    entity is AbstractMinecart && !entity.removed && entity.physics.aabb?.let { box ->
                        val half = type.width / 2.0
                        box.intersects(AABB(spawn.x - half, spawn.y, spawn.z - half, spawn.x + half, spawn.y + type.height, spawn.z + half))
                    } == true
                }
                PerItemPredictions.useMinecartOnBlock(stack, session.tags.isIn(MinecraftTagTypes.BLOCK, RAILS, rail.block), minecart, overlap)
            }
            PerItemPredictions.isSpawnEgg(path) -> useSpawnEgg(stack)
            path == "painting" || path == "item_frame" || path == "glow_item_frame" -> {
                val at = position + target.direction
                PerItemPredictions.useHangingEntityOnBlock(
                    stack = stack,
                    adjacent = at,
                    face = target.direction,
                    minY = world.dimension.minY,
                    maxY = world.dimension.maxY,
                    mayUseItemAt = {
                        player.abilities.mayBuild || AdventurePredicates.test(session, stack, InteractionComponents.CAN_PLACE_ON, at + target.direction.inverted)
                    },
                ) { canHang(stack, at, target.direction, path == "painting") }
            }

            else -> return null
        }
        if (outcome.kind != UseResultKind.FAIL && outcome.kind != UseResultKind.PASS && outcome.stack !== stack && !player.abilities.infiniteMaterials) player.items.inventory[hand] = outcome.stack
        return when (outcome.kind) {
            UseResultKind.FAIL -> UseHandler.Results.FAIL
            UseResultKind.CONSUME, UseResultKind.SERVER_SUCCESS -> UseHandler.Results.SUCCESS_NO_SWING
            else -> UseHandler.Results.SUCCESS
        }
    }

    /** Statement 29a.8 with item/use-gaps 27 to 30: whether a painting (of the largest placeable variant, then the stack's own) or a frame can be placed at [at] facing [face]. */
    private fun canHang(stack: ItemStack, at: BlockPosition, face: Directions, painting: Boolean): Boolean {
        if (!painting) return canHang(PerItemPredictions.hangingBox(at, face), at, face, false)
        val motifs = session.registries.motif
        val fitting = (session.tags.ids[PAINTING_VARIANT]?.get(PLACEABLE) ?: IntArray(0)).toList().mapNotNull { motifs.getOrNull(it) }
            .filter { canHang(PerItemPredictions.hangingBox(at, face, it.width, it.height), at, face, true) }
        val area = fitting.maxOfOrNull { it.width * it.height } ?: return false
        val size = paintingSize(stack) ?: fitting.first { it.width * it.height == area }.let { Pair(it.width, it.height) }
        return canHang(PerItemPredictions.hangingBox(at, face, size.first, size.second), at, face, true)
    }

    private fun paintingSize(stack: ItemStack): Pair<Int, Int>? {
        val variant = ItemData[stack, "minecraft:painting/variant"] ?: ItemData[stack, "minecraft:painting_variant"] ?: return null
        val motif = when (variant) {
            is Codecs.IdOr<*> -> if (variant.id >= 0) session.registries.motif.getOrNull(variant.id) else (variant.value as? Map<*, *>)?.let { return Pair((it["width"] as Number).toInt(), (it["height"] as Number).toInt()) }
            is Number -> session.registries.motif.getOrNull(variant.toInt())
            else -> session.registries.motif[ResourceLocation.of(variant.toString())]
        } ?: return null
        return Pair(motif.width, motif.height)
    }

    private fun canHang(box: AABB, at: BlockPosition, face: Directions, painting: Boolean): Boolean {
        val world = session.world
        if (!world.border.isInside(box) || !world.isSpaceEmpty(aabb = box)) return false
        fun diode(state: BlockState?) = state?.block?.identifier == REPEATER || state?.block?.identifier == COMPARATOR
        fun solid(state: BlockState?) = state.isLegacySolid()
        val supported = if (painting) {
            PerItemPredictions.paintingSupport(box, face).all { world[it].let { state -> solid(state) || diode(state) } }
        } else {
            val behind = world[at + face.inverted]
            solid(behind) || (diode(behind) && face.axis != Axes.Y)
        }
        if (!supported) return false
        return world.entities.none { entity ->
            val facing = when (entity) {
                is Painting -> entity.direction
                is ItemFrame -> entity.facing
                else -> return@none false
            }
            entity.physics.aabb?.intersects(box) == true && (facing == face || (painting && entity is Painting))
        }
    }

    /** Statement 29.4; entity/types, Creation and peaceful. */
    private fun useSpawnEgg(stack: ItemStack): ItemUseOutcome {
        val type = ItemData.entityType(stack, session.registries)?.let { session.registries.entityType[it] }
        return if (PerItemPredictions.canSpawn(type, session.world.difficulty?.difficulty == Difficulties.PEACEFUL)) ItemUseOutcome.success(stack) else ItemUseOutcome.FAIL
    }

    private fun isEntityIn(box: AABB) = session.world.entities.any { entity -> (entity !is PlayerEntity || entity.gamemode != Gamemodes.SPECTATOR) && entity.physics.aabb?.intersects(box) == true }

    private fun inWaterOrRain() = player.physics.submersion[WaterFluid] > 0.0 || player.inRain

    private fun onUseTick(stack: ItemStack, remaining: Int) {
        val path = stack.item.identifier.path
        when {
            path == "crossbow" -> Unit
            path == "brush" -> tickBrush(remaining)
            PerItemPredictions.isBundle(path) -> PerItemPredictions.tickBundle(
                stack = stack,
                remainingTicks = remaining,
                selectedIndex = stack.bundleSelectedIndex,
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
        val state = target.state
        if (state.block.identifier !in LevelEventHandler.NO_TERRAIN && state.block.identifier !in LevelEventHandler.INVISIBLE_RENDER) {
            val old = player.physics.oldRotation
            val particles = PerItemPredictions.brushDustParticles(target.position, target.direction, this.state.hand, player.mainArm, old.pitch, old.yaw, session.world.random)
            session.registries.particleType[BLOCK_PARTICLE]?.let { type ->
                val data = BlockParticleData(state, type)
                for (particle in particles) LevelEventHandler.insert(session, type, particle.position, MVec3d(particle.velocity.x, particle.velocity.y, particle.velocity.z), data)
            }
        }
        session.world.audio?.play(PerItemPredictions.brushSoundForBlock(state.block.identifier.path), target.blockPosition, 1.0f, 1.0f, SoundCategories.BLOCK, seed = session.world.soundSeeds.nextLong())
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
        if (launch.groundLiftY != 0.0) player.physics.move(Vec3d(0.0, launch.groundLiftY, 0.0))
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

    /** Statement 29.6 with item/use-gaps 16 to 18: the client never knows a cloud's owner, so only the water branch runs. */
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
        val rotation = player.physics.rotation
        val region = player.physics.aabb?.extend(InteractionMath.view(rotation.pitch, rotation.yaw) * 5.0)?.grow(1.0)
        val eyeInside = region != null && targets.candidates(player, region).any { TargetHandler.contains(it.physics.aabb!!.grow(TargetHandler.pickRadius(it)), eye) }
        val type = ItemData.entityType(stack, session.registries)?.let { session.registries.entityType[it] }
        val isBoat = type != null && (type.identifier.path.endsWith("boat") || type.identifier.path.endsWith("raft"))
        val collides = hit != null && type != null && boatCollides(hit, type.width / 2.0, type.height.toDouble())
        return PerItemPredictions.useBoatAir(stack, hit, eyeInside, isBoat, collides)
    }

    /** The box of a boat placed at [hit] against block collision shapes, the entities a boat collides with and the world border. */
    private fun boatCollides(hit: Vec3d, half: Double, height: Double): Boolean {
        val box = AABB(hit.x - half, hit.y, hit.z - half, hit.x + half, hit.y + height, hit.z + half)
        val world = session.world
        return !world.isSpaceEmpty(aabb = box) || world.hasBoatCollision(box) || world.hasBorderCollision(hit.x, hit.z, box)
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
        return (0..42).any { isArrow(inventory.getInventoryItem(it)) }
    }

    /** The client level as block predicates and bone meal read it (item/use-gaps). */
    val level = object : BlockPredicates.Level {
        override val registries get() = session.registries
        override val tags get() = session.tags
        override val minY get() = session.world.dimension.minY
        override val height get() = session.world.dimension.height
        override val seaLevel get() = session.world.seaLevel
        override fun get(position: BlockPosition) = session.world[position]
        override fun rawLight(position: BlockPosition) = session.world.getLight(position).let { max(it.block, it.sky) }
        override fun shapeContext(position: BlockPosition) = BlockSurvival.context(session.world.getBlockEntity(position))
        override fun surface(heightmap: Int, x: Int, z: Int): Int? {
            if (heightmap < 0) return null
            if (!BlockPosition.isValidColumn(x, z)) return session.world.seaLevel + 1
            val chunk = session.world.chunks[ChunkPosition(x shr 4, z shr 4)] ?: return minY
            return chunk.heightmaps[heightmap]?.let { minY + it[((z and 0x0F) shl 4) or (x and 0x0F)] }
        }

        override fun biome(position: BlockPosition) = session.world.biomes.lookup(position)
        override fun obstructed(box: AABB) = session.world.entities.any { !it.removed && PlaceableItem.blocksBuilding(it) && it.physics.aabb?.intersects(box) == true }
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
        override fun isReplaceableByFluid(state: BlockState?) = state == null || !state.isLegacySolid()
        override fun isWaterloggable(state: BlockState?) = state != null && BlockProperties.WATERLOGGED in state.properties
        override fun isWaterlogged(state: BlockState?) = state?.properties?.get(BlockProperties.WATERLOGGED) == true
        override fun fluidSourceLevel(state: BlockState?) = state?.properties?.get(BlockProperties.FLUID_LEVEL) as? Int
        override fun isWaterSource(state: BlockState?) = state?.block?.identifier == WATER && (fluidSourceLevel(state) ?: 0) == 0
        override fun isLavaSource(state: BlockState?) = state?.block?.identifier == LAVA && (fluidSourceLevel(state) ?: 0) == 0
        override fun isWaterEvaporating(position: BlockPosition) = session.world.environment.evaluate(EnvironmentAttributes.WATER_EVAPORATES, Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5))
        override fun canSurviveAfterDrain(position: BlockPosition, state: BlockState) = BlockSurvival.survives(level, position, state)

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
            session.world[position] = DestroyReactions.fluid(session, state)
        }

        override fun playSound(sound: ResourceLocation, position: Vec3d, category: SoundCategories, volume: Float, pitch: Float) {
            session.world.audio?.play(sound, position, volume, pitch, category, seed = session.world.soundSeeds.nextLong())
        }

        override fun playPlayerSound(sound: ResourceLocation, volume: Float, pitch: Float) = callbacks.playPlayerSound(sound, volume, pitch)

        override fun spawnParticle(particle: BucketBehavior.SpawnedParticle) {
            val type = session.registries.particleType[particle.type] ?: return
            LevelEventHandler.insert(session, type, particle.position, MVec3d(particle.velocity.x, particle.velocity.y, particle.velocity.z))
        }

        override fun createItem(id: ResourceLocation) = session.registries.item[id]?.let { ItemStack(it, 1) }
        override fun swingMainHandDefault() = swingMainHand()
        override fun mayUseItemAt(held: ItemStack, position: BlockPosition, face: Directions): Boolean {
            if (mayBuild) return true
            return AdventurePredicates.test(session, held, InteractionComponents.CAN_PLACE_ON, position + face.inverted)
        }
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
        val CUSHION = minecraft("cushion")
        val CUSHION_USES_COLLISION_SHAPE = minecraft("cushion_uses_collision_shape")
        val PAINTING_VARIANT = minecraft("painting_variant")
        val PLACEABLE = minecraft("placeable")
        val REPEATER = minecraft("repeater")
        val COMPARATOR = minecraft("comparator")
        val RAILS = minecraft("rails")
        val ARROWS = minecraft("arrows")
        val AIR = minecraft("air")
        val AIRS = setOf(AIR, minecraft("cave_air"), minecraft("void_air"))
        val WATER = minecraft("water")
        val LAVA = minecraft("lava")
        val POTION = minecraft("potion")
        val POTION_CONTENTS = minecraft("potion_contents")
        val BOTTLE_FILL = minecraft("item.bottle.fill")
        val HONEYCOMB = minecraft("honeycomb")
        val HONEYCOMB_WAX_ON = minecraft("item.honeycomb.wax_on")
        val GROWING_PLANT_CROP = minecraft("block.growing_plant.crop")
        val AXES = minecraft("axes")
        val COPPER_GOLEM_STATUE = minecraft("copper_golem_statue")
        val COPPER_GOLEM = minecraft("copper_golem")
        const val WAX_ON = 3003
    }
}
