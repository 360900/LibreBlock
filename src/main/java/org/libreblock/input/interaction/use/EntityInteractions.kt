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

package org.libreblock.input.interaction.use

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.TargetHandler
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityEffects.randomX
import org.libreblock.data.entities.EntityEffects.randomY
import org.libreblock.data.entities.EntityEffects.randomZ
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.entities.Ageable
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Cushion
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.InteractionEntity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.animal.Armadillo
import org.libreblock.data.entities.entities.animal.Axolotl
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.animal.Cat
import org.libreblock.data.entities.entities.animal.Chicken
import org.libreblock.data.entities.entities.animal.CopperGolem
import org.libreblock.data.entities.entities.animal.Cow
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.entities.entities.animal.Frog
import org.libreblock.data.entities.entities.animal.Goat
import org.libreblock.data.entities.entities.animal.IronGolem
import org.libreblock.data.entities.entities.animal.Mooshroom
import org.libreblock.data.entities.entities.animal.Ocelot
import org.libreblock.data.entities.entities.animal.Panda
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.animal.PolarBear
import org.libreblock.data.entities.entities.animal.Rabbit
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.SnowGolem
import org.libreblock.data.entities.entities.animal.Turtle
import org.libreblock.data.entities.entities.animal.Wolf
import org.libreblock.data.entities.entities.animal.hoglin.Hoglin
import org.libreblock.data.entities.entities.animal.water.AbstractFish
import org.libreblock.data.entities.entities.animal.water.Dolphin
import org.libreblock.data.entities.entities.animal.water.Salmon
import org.libreblock.data.entities.entities.animal.water.Squid
import org.libreblock.data.entities.entities.animal.water.Tadpole
import org.libreblock.data.entities.entities.animal.water.TropicalFish
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.LeashFenceKnotEntity
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.monster.Allay
import org.libreblock.data.entities.entities.monster.Bogged
import org.libreblock.data.entities.entities.monster.Creeper
import org.libreblock.data.entities.entities.monster.SulfurCube
import org.libreblock.data.entities.entities.monster.ZombieVillager
import org.libreblock.data.entities.entities.monster.piglin.Piglin
import org.libreblock.data.entities.entities.npc.villager.AbstractVillager
import org.libreblock.data.entities.entities.npc.villager.Villager
import org.libreblock.data.entities.entities.npc.villager.WanderingTrader
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.entities.entities.vehicle.ChestMinecart
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.entities.entities.vehicle.FurnaceMinecart
import org.libreblock.data.entities.entities.vehicle.HopperMinecart
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.entities.entities.vehicle.boat.ChestBoat
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemBehaviorHelpers
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.item.behavior.PlayerInventoryOps
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.use.UseHandler.Results
import org.libreblock.modding.event.events.OpenBlockEditorEvent
import org.libreblock.protocol.network.session.play.tick.Ticks
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.tags.MinecraftTagTypes
import java.util.Random
import kotlin.math.max
import kotlin.math.min

/** The entity's own interaction the client predicts after sending `minecraft:interact`, see spec `entity/interaction-results`. */
class EntityInteractions(private val use: UseHandler) {
    private val session = use.session
    private val player get() = session.player
    private val inventory get() = player.items.inventory
    private val ops get() = PlayerInventoryOps(inventory)
    private val sneaking get() = player.isSneaking
    private val infinite get() = player.abilities.infiniteMaterials
    private val mounts = MountInteractions(use, this)
    private val Results.success get() = this == Results.SUCCESS || this == Results.SUCCESS_NO_SWING

    private fun ItemStack?.isItem(item: ResourceLocation) = this?.item?.identifier == item
    fun tagged(tag: ResourceLocation, stack: ItemStack?) = stack != null && session.tags.isIn(MinecraftTagTypes.ITEM, tag, stack.item)
    private fun food(type: String, stack: ItemStack?) = tagged(minecraft("${type}_food"), stack)
    private fun item(id: ResourceLocation, components: Map<ResourceLocation, Any?> = emptyMap()) = session.registries.item[id]?.let { ItemStack(it, 1, components = ItemComponents(components)) }
    private fun dye(stack: ItemStack) = (InteractionComponents[stack, DYE, session.registries] as? Number)?.toInt()
    private fun owned(entity: TamableAnimal) = entity.owner != null && entity.owner == player.uuid

    /** Shrink. */
    fun shrink(hand: Hands, stack: ItemStack) {
        if (!infinite) inventory[hand] = stack.with(count = stack.count - 1)
    }

    /** U. */
    private fun consume(hand: Hands, stack: ItemStack) {
        shrink(hand, stack)
        use.remainder(hand, stack)
    }

    /** Voice pitch draws, or any pitch of two entity `f`. */
    fun voice(entity: Entity) {
        entity.random.nextFloat()
        entity.random.nextFloat()
    }

    /** One `minecraft:happy_villager` at (random x(1), random y + 0.5, random z(1)). */
    fun happy(entity: Entity) = with(entity) { particle(EntityEffects.HAPPY_VILLAGER, Vec3d(randomX(1.0), randomY() + 0.5, randomZ(1.0))) }

    /** A muted sound call only draws its sound seed. */
    fun mutedSound() {
        session.world.soundSeeds.nextLong()
    }

    private fun entitySound(entity: Entity, sound: ResourceLocation, category: SoundCategories, volume: Float = 1.0f) {
        val seed = session.world.soundSeeds.nextLong()
        session.world.audio?.play(EntityFollowingSound(sound, category, volume, 1.0f, entity, Random(seed)))
    }

    private fun filled(hand: Hands, stack: ItemStack, result: ItemStack?, shortcut: Boolean = true) {
        if (result == null) return
        inventory[hand] = if (shortcut) ItemBehaviorHelpers.filledResult(stack, result, infinite, ops, use.predictions::swingMainHand)
        else ItemBehaviorHelpers.filledResultWithoutShortcut(stack, result, infinite, ops, use.predictions::swingMainHand)
    }

    /** Statements 7 to 53. */
    fun interact(entity: Entity, hand: Hands, stack: ItemStack?): Results = when (entity) {
        is Mob -> mob(entity, hand, stack)
        is ItemFrame -> if (entity.item == null && stack == null) Results.PASS else Results.SUCCESS
        is LeashFenceKnotEntity -> Results.SUCCESS
        is ArmorStand -> if (entity.isMarker || stack.isItem(NAME_TAG)) default(entity, stack) else Results.SUCCESS_NO_SWING
        is Cushion -> if (sneaking || entity.attachment.passengers.isNotEmpty()) Results.PASS else Results.SUCCESS_NO_SWING
        is InteractionEntity -> if (entity.isResponsive) Results.SUCCESS else Results.SUCCESS_NO_SWING
        is Boat -> boat(entity, stack)
        is Minecart -> if (!sneaking && entity.attachment.passengers.isEmpty()) Results.SUCCESS_NO_SWING.also { entity.use() } else Results.PASS
        is ChestMinecart, is HopperMinecart -> Results.SUCCESS
        is FurnaceMinecart -> furnace(entity, hand, stack)
        is CommandBlockMinecart -> if (use.canUseGameMasterBlocks()) Results.SUCCESS.also { session.events.fire(OpenBlockEditorEvent(session, null, entity)) } else Results.PASS
        else -> default(entity, stack)
    }

    /** Statement 8. */
    private fun default(entity: Entity, stack: ItemStack?): Results {
        if (stack.isItem(SHEARS) && cut(entity)) return Results.SUCCESS
        if (entity is Boat && !entity.removed) leash(entity, stack)?.let { return it }
        return Results.PASS
    }

    /** other/gaps-5 statement 15.4. */
    private fun cut(holder: Entity): Boolean {
        val centre = holder.physics.aabb?.center ?: holder.physics.position
        val box = AABB(centre.x - LEASH_RANGE, centre.y - LEASH_RANGE, centre.z - LEASH_RANGE, centre.x + LEASH_RANGE, centre.y + LEASH_RANGE, centre.z + LEASH_RANGE)
        val leashed = session.world.entities.filter { it !== holder && (it is Mob || it is Boat) && it.physics.aabb?.intersects(box) == true && it.attachment.leashHolder === holder }.toMutableList()
        if (holder.attachment.leashHolder != null) leashed += holder
        for (entity in leashed) entity.attachment.link(0)
        return leashed.isNotEmpty()
    }

    private fun locked(stack: ItemStack) = PerItemPredictions.enchantmentEffects(stack, "prevent_armor_change", session.registries)?.isNotEmpty() ?: (ItemData.enchantment(stack, "minecraft:binding_curse", session.registries) > 0)

    /** other/gaps-5 statement 15.5. */
    private fun shear(mob: LivingEntity): Boolean {
        val slot = SHEARING.firstOrNull { slot ->
            val worn = mob.equipment[slot] ?: return@firstOrNull false
            (ItemData[worn, "minecraft:equippable"] as? Map<*, *>)?.get("can_be_sheared") == true && ItemData.equippable(worn)?.slot == slot && (player.gamemode == Gamemodes.CREATIVE || !locked(worn))
        } ?: return false
        val equippable = mob.equipment[slot]?.let { ItemData[it, "minecraft:equippable"] as? Map<*, *> }
        mob.equipment[slot] = null
        if (equippable?.get("shearing_sound") != null) mutedSound()
        return true
    }

    /** other/gaps-5 statements 15.6 and 15.7. */
    private fun leash(entity: Entity, stack: ItemStack?): Results? {
        val holder = entity.attachment.leashHolder
        if (holder === player) return Results.SUCCESS
        if (stack.isItem(LEAD) && holder !is PlayerEntity) return Results.SUCCESS_NO_SWING
        return null
    }

    /** Statement 7. */
    private fun mob(mob: Mob, hand: Hands, stack: ItemStack?): Results {
        if (!mob.isAlive) return Results.PASS
        if (stack != null) {
            if (stack.isItem(NAME_TAG) && use.predictions.interact(mob, stack)) return Results.SUCCESS
            if (PerItemPredictions.isSpawnEgg(stack.item.identifier.path)) return Results.SUCCESS_NO_SWING
            if (stack.isItem(SHEARS)) {
                if (cut(mob)) return Results.SUCCESS
                val free = if (mob is Wolf) owned(mob) else mob.attachment.passengers.isEmpty()
                if (mob !is AbstractVillager && free && !sneaking && shear(mob)) return Results.SUCCESS
            }
        }
        leash(mob, stack)?.let { return it }
        val result = if (mob is AgeableMob && VehicleEquipment.mount(mob)) mounts.own(mob, hand, stack) else own(mob, hand, stack)
        return if (result.success) result else Results.PASS
    }

    /** Parts 5 to 9. */
    private fun own(mob: Mob, hand: Hands, stack: ItemStack?): Results = when (mob) {
        is Villager -> villager(mob, hand, stack)
        is WanderingTrader -> if (mob.isBaby) dandelion(mob, hand, stack) else Results.SUCCESS_NO_SWING
        is ZombieVillager -> zombieVillager(mob, hand, stack)
        is Mooshroom -> mooshroom(mob, hand, stack)
        is Cow -> cow(mob, hand, stack)
        is Goat -> goat(mob, hand, stack)
        is Sniffer -> sniffer(mob, hand, stack)
        is Sheep -> sheep(mob, hand, stack)
        is Wolf -> wolf(mob, hand, stack)
        is Cat -> cat(mob, hand, stack)
        is Ocelot -> ocelot(mob, hand, stack)
        is Parrot -> parrot(mob, hand, stack)
        is Fox -> animal(mob, hand, stack, food("fox", stack)) { consume(hand, stack!!); if (!mob.isSilent) mutedSound() }
        is Frog -> animal(mob, hand, stack, food("frog", stack)) { consume(hand, stack!!); mutedSound() }
        is Chicken, is Rabbit, is Turtle, is Hoglin -> animal(mob as AgeableMob, hand, stack, food(mob.type.identifier.path, stack))
        is PolarBear -> animal(mob, hand, stack, false)
        is Squid -> dandelion(mob, hand, stack)
        is Tadpole -> tadpole(mob, hand, stack)
        is AbstractFish -> fish(mob, hand, stack) ?: Results.PASS
        is Axolotl -> axolotl(mob, hand, stack)
        is SulfurCube -> sulfurCube(mob, hand, stack)
        is SnowGolem -> if (stack.isItem(SHEARS) && mob.hasPumpkinHat) Results.SUCCESS else Results.PASS
        is Bogged -> if (stack.isItem(SHEARS) && !mob.isSheared) Results.SUCCESS else Results.PASS
        is Allay -> allay(mob, hand, stack)
        is CopperGolem -> copperGolem(mob, stack)
        is Creeper -> creeper(mob, stack)
        is Piglin -> if (!mob.isBaby && stack.isItem(GOLD_INGOT) && (mob.isDancing || !tagged(PIGLIN_LOVED, mob.equipment[EquipmentSlots.OFF_HAND]))) Results.SUCCESS else Results.PASS
        is IronGolem -> ironGolem(mob, hand, stack)
        is Panda -> panda(mob, hand, stack)
        is Dolphin -> dolphin(mob, hand, stack)
        is Bee -> bee(mob, hand, stack)
        is Armadillo -> armadillo(mob, hand, stack)
        else -> Results.PASS
    }

    /** Statements 15 to 17. */
    private fun boat(boat: Boat, stack: ItemStack?): Results {
        val result = default(boat, stack)
        if (result != Results.PASS) return result
        if (!sneaking && boat.underwaterTicks < UNDERWATER_LIMIT) return Results.SUCCESS
        if (boat !is ChestBoat || boat.attachment.passengers.isEmpty() && boat.physics.submersion.eye !is WaterFluid && !sneaking) return Results.PASS
        return Results.SUCCESS
    }

    /** Statement 20. */
    private fun furnace(cart: FurnaceMinecart, hand: Hands, stack: ItemStack?): Results {
        if (stack != null && tagged(FURNACE_MINECART_FUEL, stack) && cart.fuel + FUEL_PER_ITEM <= FUEL_CAP) {
            cart.fuel += FUEL_PER_ITEM
            shrink(hand, stack)
        }
        return Results.SUCCESS
    }

    /** Statement 23. */
    private fun villager(villager: Villager, hand: Hands, stack: ItemStack?): Results {
        if (villager.isSleeping) return dandelion(villager, hand, stack)
        if (villager.isBaby) villager.unhappyCounter = 40
        return Results.SUCCESS
    }

    /** Statement 25. */
    private fun zombieVillager(villager: ZombieVillager, hand: Hands, stack: ItemStack?): Results {
        if (stack == null || !stack.isItem(GOLDEN_APPLE)) return Results.PASS
        if (session.registries.statusEffect[WEAKNESS]?.let { it in villager.effects } == true) shrink(hand, stack)
        return Results.SUCCESS_NO_SWING
    }

    /** Statement 26; [eat] is the item use and the eating hook. */
    fun <T> animal(mob: T, hand: Hands, stack: ItemStack?, food: Boolean, eat: () -> Unit = { consume(hand, stack!!) }): Results where T : Mob, T : Ageable {
        if (!food) return dandelion(mob, hand, stack)
        if (!mob.isBaby || mob.ageLocked) return Results.SUCCESS_NO_SWING
        eat()
        return Results.SUCCESS
    }

    /** Statement 26.2, other/gaps-5 statement 17.2. */
    fun <T> dandelion(mob: T, hand: Hands, stack: ItemStack?): Results where T : Mob, T : Ageable {
        if (stack == null || !stack.isItem(GOLDEN_DANDELION) || !mob.isBaby || mob.dandelionCooldown != 0 || session.tags.isIn(MinecraftTagTypes.ENTITY_TYPE, CANNOT_BE_AGE_LOCKED, mob.type)) return Results.PASS
        mob.ageLocked = !mob.ageLocked
        if (mob.ageLocked) mob.persistenceRequired = true
        mob.dandelionCooldown = DANDELION_COOLDOWN
        shrink(hand, stack)
        mutedSound()
        if (mob is Dolphin) mob.rawAge = DOLPHIN_DANDELION_AGE
        if (mob is Tadpole) mob.localAge = 0
        return Results.SUCCESS
    }

    /** The goat and sniffer eating hook: one level `f` for the pitch (statement 27). */
    private fun levelPitch() {
        session.world.random.nextFloat()
        mutedSound()
    }

    /** Statements 27.4, 28 and 36. */
    private fun goat(goat: Goat, hand: Hands, stack: ItemStack?): Results {
        if (stack.isItem(BUCKET) && !goat.isBaby) return milk(hand, stack!!, if (goat.isScreaming) GOAT_SCREAMING_MILK else GOAT_MILK)
        val result = animal(goat, hand, stack, food("goat", stack)) { consume(hand, stack!!); levelPitch() }
        if (result.success && food("goat", inventory[hand])) levelPitch()
        return result
    }

    /** Statements 27.5 and 28. */
    private fun sniffer(sniffer: Sniffer, hand: Hands, stack: ItemStack?): Results {
        val food = food("sniffer", stack)
        val result = animal(sniffer, hand, stack, food) { consume(hand, stack!!); levelPitch() }
        if (result.success && food) levelPitch()
        return result
    }

    /** Statement 36. */
    private fun milk(hand: Hands, stack: ItemStack, sound: ResourceLocation): Results {
        if (!player.isSilent) use.predictions.callbacks.playPlayerSound(sound, 1.0f, 1.0f, SoundCategories.PLAYER)
        filled(hand, stack, item(MILK_BUCKET))
        return Results.SUCCESS
    }

    private fun cow(cow: Cow, hand: Hands, stack: ItemStack?): Results {
        if (stack.isItem(BUCKET) && !cow.isBaby) return milk(hand, stack!!, COW_MILK)
        return animal(cow, hand, stack, food("cow", stack))
    }

    /** Statement 37. */
    private fun mooshroom(cow: Mooshroom, hand: Hands, stack: ItemStack?): Results {
        if (stack != null && !cow.isBaby) {
            if (stack.isItem(BOWL)) {
                val effects = cow.stewEffects
                cow.stewEffects = null
                filled(hand, stack, if (effects != null) item(SUSPICIOUS_STEW, mapOf(SUSPICIOUS_STEW_EFFECTS to effects)) else item(MUSHROOM_STEW), false)
                if (!cow.isSilent) mutedSound()
                return Results.SUCCESS
            }
            if (stack.isItem(SHEARS)) return Results.SUCCESS
            val flower = FLOWERS[stack.item.identifier]
            val effect = flower?.let { session.registries.statusEffect[it.first] }
            if (cow.variant == Mooshroom.MooshroomVariants.BROWN && flower != null && effect != null) {
                if (cow.stewEffects != null) return Results.SUCCESS
                shrink(hand, stack)
                cow.stewEffects = listOf(linkedMapOf("type_id" to session.registries.statusEffect.getId(effect), "duration" to flower.second))
                if (!cow.isSilent) mutedSound()
                return Results.SUCCESS
            }
        }
        return cow(cow, hand, stack)
    }

    /** Statements 35.1 and 38. */
    private fun sheep(sheep: Sheep, hand: Hands, stack: ItemStack?): Results {
        if (stack.isItem(SHEARS)) return Results.SUCCESS_NO_SWING
        if (stack != null && sheep.isAlive && !sheep.isSheared && tagged(SHEEP_WOOL_DYES, stack)) {
            val dye = dye(stack)
            if (dye == null || dye == sheep.woolDye.ordinal) return Results.SUCCESS_NO_SWING
            entitySound(sheep, DYE_USE, SoundCategories.PLAYER)
            return Results.SUCCESS
        }
        return animal(sheep, hand, stack, food("sheep", stack))
    }

    private fun repairs(armor: ItemStack, stack: ItemStack): Boolean {
        val items = InteractionComponents.map(armor, REPAIRABLE, session.registries)?.get("items") as? Codecs.IdSet ?: return false
        items.tag?.let { return session.tags.isIn(MinecraftTagTypes.ITEM, ResourceLocation.of(it.removePrefix("#")), stack.item) }
        return items.ids?.contains(session.registries.item.getId(stack.item)) == true
    }

    /** Statement 39. */
    private fun wolf(wolf: Wolf, hand: Hands, stack: ItemStack?): Results {
        val food = food("wolf", stack)
        if (!wolf.isTamed) return animal(wolf, hand, stack, food)
        val owned = owned(wolf)
        if (stack != null) {
            if (food && wolf.healable) {
                val heal = ItemData.food(stack)?.let { 2.0f * it.nutrition } ?: 2.0f
                consume(hand, stack)
                wolf.heal(heal)
                return Results.SUCCESS
            }
            if (tagged(WOLF_COLLAR_DYES, stack) && owned) {
                val dye = dye(stack)
                if (dye != null && dye != wolf.collar) {
                    entitySound(wolf, DYE_USE, SoundCategories.PLAYER)
                    wolf.collar = dye
                    shrink(hand, stack)
                    return Results.SUCCESS
                }
            } else {
                val armored = VehicleEquipment.wears(wolf, EquipmentSlots.BODY)
                if (VehicleEquipment.wearable(wolf, stack, EquipmentSlots.BODY) && !armored && owned && !wolf.isBaby) {
                    wolf.equipment[EquipmentSlots.BODY] = stack.with(count = 1)
                    shrink(hand, stack)
                    return Results.SUCCESS
                }
                val armor = wolf.equipment[EquipmentSlots.BODY]
                val damage = armor?.let { ItemData.damage(it) } ?: 0
                if (armor != null && wolf.isSitting && armored && owned && damage > 0 && repairs(armor, stack)) {
                    inventory[hand] = stack.with(count = stack.count - 1)
                    if (!wolf.isSilent) mutedSound()
                    val repaired = max(0, damage - ((ItemData.maxDamage(armor) ?: 0) * WOLF_REPAIR).toInt())
                    wolf.equipment[EquipmentSlots.BODY] = armor.copy(components = armor.components.copy(added = armor.components.added + (DAMAGE to repaired)))
                    return Results.SUCCESS
                }
            }
        }
        val result = animal(wolf, hand, stack, food)
        return if (!result.success && owned) Results.SUCCESS else result
    }

    /** Statement 40. */
    private fun cat(cat: Cat, hand: Hands, stack: ItemStack?): Results {
        val food = food("cat", stack)
        if (!cat.isTamed) return if (food) Results.SUCCESS else animal(cat, hand, stack, false)
        val eat = { consume(hand, stack!!); if (!cat.isSilent && cat.hasEatSound) mutedSound() }
        if (!owned(cat)) return animal(cat, hand, stack, food, eat)
        if (stack != null && tagged(CAT_COLLAR_DYES, stack)) {
            val dye = dye(stack)
            if (dye != null && dye != cat.collar) return Results.SUCCESS
        } else if (food && cat.healable) return Results.SUCCESS
        val result = animal(cat, hand, stack, food, eat)
        return if (result.success) result else Results.SUCCESS
    }

    /** Statement 41. */
    private fun ocelot(ocelot: Ocelot, hand: Hands, stack: ItemStack?): Results {
        val food = food("ocelot", stack)
        if (!ocelot.isTrusting && food && TargetHandler.distance2(player.physics.position, ocelot.physics.position) < OCELOT_REACH) {
            consume(hand, stack!!)
            return Results.SUCCESS
        }
        return animal(ocelot, hand, stack, food)
    }

    /** Statement 42. */
    private fun parrot(parrot: Parrot, hand: Hands, stack: ItemStack?): Results {
        if (!parrot.isTamed && food("parrot", stack)) {
            consume(hand, stack!!)
            if (!parrot.isSilent) {
                voice(parrot)
                mutedSound()
            }
            return Results.SUCCESS
        }
        if (!tagged(PARROT_POISONOUS_FOOD, stack)) return if (parrot.physics.onGround && parrot.isTamed && owned(parrot)) Results.SUCCESS else animal(parrot, hand, stack, false)
        consume(hand, stack!!)
        val poison = session.registries.statusEffect[POISON]
        if (poison != null && !session.tags.isIn(MinecraftTagTypes.ENTITY_TYPE, IMMUNE_TO_POISON, parrot.type)) {
            val existing = parrot.effects[poison]
            if (existing == null || existing.amplifier == 0 && !existing.infinite && existing.remaining < PARROT_POISON) parrot.effects += StatusEffectInstance(poison, 0, Ticks(PARROT_POISON))
        }
        return Results.SUCCESS
    }

    /** Statements 30 and 31: null when the pickup does not apply. */
    private fun bucket(mob: Mob, hand: Hands, stack: ItemStack?, held: ResourceLocation, bucket: ResourceLocation): Results? {
        if (stack == null || !mob.isAlive || !stack.isItem(held)) return null
        if (!mob.isSilent) mutedSound()
        val data = linkedMapOf<String, Any>()
        if (!mob.hasAi) data["NoAI"] = TRUE
        if (mob.isSilent) data["Silent"] = TRUE
        if (!mob.hasGravity) data["NoGravity"] = TRUE
        if (mob.persistenceRequired) data["PersistenceRequired"] = TRUE
        data["Health"] = mob.health.toFloat()
        val components = linkedMapOf<ResourceLocation, Any?>()
        mob.customName?.let { components[CUSTOM_NAME] = it.toNbt() }
        components[BUCKET_ENTITY_DATA] = data
        when (mob) {
            is Salmon -> components[SALMON_SIZE] = mob.size
            is TropicalFish -> {
                components[TROPICAL_FISH_PATTERN] = mob.packed and 0xFFFF
                components[TROPICAL_FISH_BASE_COLOR] = mob.baseColor.ordinal
                components[TROPICAL_FISH_PATTERN_COLOR] = mob.patternColor.ordinal
            }

            is Axolotl -> {
                components[AXOLOTL_VARIANT] = mob.variant.ordinal
                data["Age"] = if (mob.isBaby) -1 else 1
                data["AgeLocked"] = if (mob.ageLocked) TRUE else FALSE
            }

            is Tadpole -> {
                data["Age"] = mob.localAge
                data["AgeLocked"] = if (mob.ageLocked) TRUE else FALSE
            }

            is SulfurCube -> {
                mob.equipment[EquipmentSlots.BODY]?.let { components[SULFUR_CUBE_CONTENT] = ItemStackTemplate(session.registries.item.getId(it.item), it.count, it.components) }
                data["age"] = if (mob.isBaby) -1 else 1
                data["age_locked"] = if (mob.ageLocked) TRUE else FALSE
            }
        }
        filled(hand, stack, item(bucket, components) ?: return null, false)
        mob.attachment.link(0)
        session.world.entities.remove(mob)
        return Results.SUCCESS
    }

    /** Statement 32. */
    private fun fish(fish: AbstractFish, hand: Hands, stack: ItemStack?) = bucket(fish, hand, stack, WATER_BUCKET, minecraft("${fish.type.identifier.path}_bucket"))

    private fun axolotl(axolotl: Axolotl, hand: Hands, stack: ItemStack?): Results {
        bucket(axolotl, hand, stack, WATER_BUCKET, AXOLOTL_BUCKET)?.let { return it }
        return animal(axolotl, hand, stack, food("axolotl", stack)) { if (stack.isItem(TROPICAL_FISH_BUCKET)) filled(hand, stack!!, item(WATER_BUCKET)) else consume(hand, stack!!) }
    }

    /** Statement 33. */
    private fun tadpole(tadpole: Tadpole, hand: Hands, stack: ItemStack?): Results {
        if (stack != null && tagged(FROG_FOOD, stack) && !tadpole.ageLocked) {
            shrink(hand, stack)
            tadpole.localAge += 20 * ((max(0, TADPOLE_GROWTH_AGE - tadpole.localAge) / 20) * 0.1f).toInt()
            happy(tadpole)
            return Results.SUCCESS
        }
        dandelion(tadpole, hand, stack).let { if (it.success) return it }
        return bucket(tadpole, hand, stack, WATER_BUCKET, TADPOLE_BUCKET) ?: Results.PASS
    }

    /** Statement 34. */
    private fun sulfurCube(cube: SulfurCube, hand: Hands, stack: ItemStack?): Results {
        if (cube.isBaby) {
            if (stack == null || !tagged(SULFUR_CUBE_FOOD, stack) || cube.ageLocked) return dandelion(cube, hand, stack)
            consume(hand, stack)
            if (!cube.isSilent) {
                voice(cube)
                mutedSound()
            }
            return Results.SUCCESS
        }
        if (cube.fuse >= 0) return Results.PASS
        val body = cube.equipment[EquipmentSlots.BODY]
        if (stack.isItem(SHEARS) && body != null) return Results.SUCCESS
        if (stack != null && tagged(SULFUR_CUBE_SWALLOWABLE, stack)) {
            if (body?.item == stack.item) return Results.PASS
            if (!cube.isSilent) mutedSound()
            shrink(hand, stack)
            return Results.SUCCESS_NO_SWING
        }
        return bucket(cube, hand, stack, BUCKET, SULFUR_CUBE_BUCKET) ?: Results.PASS
    }

    /** Statement 44. */
    private fun allay(allay: Allay, hand: Hands, stack: ItemStack?): Results {
        val held = allay.equipment[EquipmentSlots.MAIN_HAND]
        if (stack != null && allay.isDancing && tagged(DUPLICATES_ALLAYS, stack) && allay.canDuplicate) {
            allay.canDuplicate = false
            entitySound(allay, AMETHYST_CHIME, SoundCategories.NEUTRAL, 2.0f)
            shrink(hand, stack)
            return Results.SUCCESS
        }
        if (held == null && stack != null) {
            allay.equipment[EquipmentSlots.MAIN_HAND] = stack.with(count = 1)
            shrink(hand, stack)
            entitySound(allay, ALLAY_ITEM_GIVEN, SoundCategories.NEUTRAL, 2.0f)
            return Results.SUCCESS
        }
        if (held == null || hand != Hands.MAIN || stack != null) return Results.PASS
        allay.equipment[EquipmentSlots.MAIN_HAND] = null
        entitySound(allay, ALLAY_ITEM_TAKEN, SoundCategories.NEUTRAL, 2.0f)
        val (type, duration) = InteractionComponents.animation(held, InteractionComponents.INTERACT_ANIMATION)
        allay.startSwing(Hands.MAIN, SwingTypes[type], duration)
        ops.insert(held, infinite)
        return Results.SUCCESS
    }

    /** Statement 45. */
    private fun copperGolem(golem: CopperGolem, stack: ItemStack?): Results {
        if (stack == null && golem.equipment[EquipmentSlots.MAIN_HAND] != null) {
            golem.equipment[EquipmentSlots.MAIN_HAND] = null
            return Results.SUCCESS
        }
        if (stack.isItem(SHEARS) && tagged(SHEARABLE_FROM_COPPER_GOLEM, golem.equipment[EquipmentSlots.SADDLE])) return Results.SUCCESS
        return Results.PASS
    }

    /** Statement 46. */
    private fun creeper(creeper: Creeper, stack: ItemStack?): Results {
        if (!tagged(CREEPER_IGNITERS, stack)) return Results.PASS
        val pitch = 0.8f + 0.4f * creeper.random.nextFloat()
        val seed = session.world.soundSeeds.nextLong()
        session.world.audio?.playLevel(if (stack.isItem(FIRE_CHARGE)) FIRE_CHARGE_USE else FLINT_AND_STEEL_USE, creeper.physics.position, SoundCategories.HOSTILE, 1.0f, pitch, seed = seed)
        return Results.SUCCESS
    }

    /** Statement 48. */
    private fun ironGolem(golem: IronGolem, hand: Hands, stack: ItemStack?): Results {
        if (stack == null || !stack.isItem(IRON_INGOT) || !golem.healable) return Results.PASS
        golem.heal(IRON_GOLEM_HEAL)
        voice(golem)
        if (!golem.isSilent) mutedSound()
        shrink(hand, stack)
        return Results.SUCCESS
    }

    /** Statement 49. */
    private fun panda(panda: Panda, hand: Hands, stack: ItemStack?): Results {
        if (panda.isScared) return Results.PASS
        if (panda.isOnBack) {
            panda.isOnBack = false
            return Results.SUCCESS
        }
        if (food("panda", stack)) {
            if (!panda.isBaby || panda.ageLocked) return Results.PASS
            consume(hand, stack!!)
            return Results.SUCCESS_NO_SWING
        }
        return if (panda.isBaby && Hands.VALUES.any { inventory[it].isItem(GOLDEN_DANDELION) }) animal(panda, hand, stack, false) else Results.PASS
    }

    /** Statement 50. */
    private fun dolphin(dolphin: Dolphin, hand: Hands, stack: ItemStack?): Results {
        if (stack == null || !tagged(FISHES, stack)) return dandelion(dolphin, hand, stack)
        if (dolphin.isBaby && !dolphin.ageLocked) {
            shrink(hand, stack)
            grow(dolphin)
        } else {
            dolphin.hasFish = true
            shrink(hand, stack)
        }
        return Results.SUCCESS
    }

    /** Statement 50.2 and 50.3. */
    private fun grow(dolphin: Dolphin) {
        val age = growth(dolphin.rawAge)
        dolphin.rawAge = age
        if (age != 0) return
        dolphin.isBaby = false
        val vehicle = dolphin.attachment.vehicle
        if (vehicle is Boat && vehicle.dimensions.x <= dolphin.dimensions.x) dolphin.attachment.dismount()
    }

    /** Statement 51. */
    private fun bee(bee: Bee, hand: Hands, stack: ItemStack?): Results {
        val food = food("bee", stack)
        if (food && stack!!.item.identifier in BEE_FLOWERS) {
            consume(hand, stack)
            return Results.SUCCESS
        }
        return animal(bee, hand, stack, food)
    }

    /** Statement 52. */
    private fun armadillo(armadillo: Armadillo, hand: Hands, stack: ItemStack?): Results {
        if (stack.isItem(BRUSH) && !armadillo.isBaby) return Results.SUCCESS
        if (armadillo.state != Armadillo.States.IDLE) return Results.FAIL
        return animal(armadillo, hand, stack, food("armadillo", stack)) {
            consume(hand, stack!!)
            if (!armadillo.isSilent) {
                voice(armadillo)
                mutedSound()
            }
        }
    }

    companion object {
        const val LEASH_RANGE = 16.0
        const val DANDELION_COOLDOWN = 40
        const val UNDERWATER_LIMIT = 60
        const val FUEL_PER_ITEM = 3600
        const val FUEL_CAP = 32000
        const val TADPOLE_GROWTH_AGE = 24000
        const val OCELOT_REACH = 9.0
        const val WOLF_REPAIR = 0.125f
        const val IRON_GOLEM_HEAL = 25.0f
        const val PARROT_POISON = 900
        const val DOLPHIN_DANDELION_AGE = -24000
        private const val TRUE: Byte = 1
        private const val FALSE: Byte = 0

        /** Statement 50.2: the raw age after one growth. */
        fun growth(raw: Int) = min(0, -1 + 20 * ((-raw / 20) * 0.1f).toInt())

        private val NAME_TAG = minecraft("name_tag")
        private val SHEARS = minecraft("shears")
        private val LEAD = minecraft("lead")
        private val BUCKET = minecraft("bucket")
        private val WATER_BUCKET = minecraft("water_bucket")
        private val MILK_BUCKET = minecraft("milk_bucket")
        private val AXOLOTL_BUCKET = minecraft("axolotl_bucket")
        private val TADPOLE_BUCKET = minecraft("tadpole_bucket")
        private val SULFUR_CUBE_BUCKET = minecraft("sulfur_cube_bucket")
        private val TROPICAL_FISH_BUCKET = minecraft("tropical_fish_bucket")
        private val BOWL = minecraft("bowl")
        private val MUSHROOM_STEW = minecraft("mushroom_stew")
        private val SUSPICIOUS_STEW = minecraft("suspicious_stew")
        private val GOLDEN_DANDELION = minecraft("golden_dandelion")
        private val GOLDEN_APPLE = minecraft("golden_apple")
        private val GOLD_INGOT = minecraft("gold_ingot")
        private val IRON_INGOT = minecraft("iron_ingot")
        private val FIRE_CHARGE = minecraft("fire_charge")
        private val BRUSH = minecraft("brush")
        private val BEE_FLOWERS = setOf(minecraft("wither_rose"), minecraft("open_eyeblossom"), minecraft("closed_eyeblossom"))

        private val CANNOT_BE_AGE_LOCKED = minecraft("cannot_be_age_locked")
        private val IMMUNE_TO_POISON = minecraft("immune_to_poison")
        private val FURNACE_MINECART_FUEL = minecraft("furnace_minecart_fuel")
        private val FROG_FOOD = minecraft("frog_food")
        private val SULFUR_CUBE_FOOD = minecraft("sulfur_cube_food")
        private val SULFUR_CUBE_SWALLOWABLE = minecraft("sulfur_cube_swallowable")
        private val SHEEP_WOOL_DYES = minecraft("sheep_wool_dyes")
        private val WOLF_COLLAR_DYES = minecraft("wolf_collar_dyes")
        private val CAT_COLLAR_DYES = minecraft("cat_collar_dyes")
        private val PARROT_POISONOUS_FOOD = minecraft("parrot_poisonous_food")
        private val DUPLICATES_ALLAYS = minecraft("duplicates_allays")
        private val SHEARABLE_FROM_COPPER_GOLEM = minecraft("shearable_from_copper_golem")
        private val CREEPER_IGNITERS = minecraft("creeper_igniters")
        private val PIGLIN_LOVED = minecraft("piglin_loved")
        private val FISHES = minecraft("fishes")

        private val WEAKNESS = minecraft("weakness")
        private val POISON = minecraft("poison")

        private val COW_MILK = minecraft("entity.cow.milk")
        private val GOAT_MILK = minecraft("entity.goat.milk")
        private val GOAT_SCREAMING_MILK = minecraft("entity.goat.screaming.milk")
        private val DYE_USE = minecraft("item.dye.use")
        private val AMETHYST_CHIME = minecraft("block.amethyst_block.chime")
        private val ALLAY_ITEM_GIVEN = minecraft("entity.allay.item_given")
        private val ALLAY_ITEM_TAKEN = minecraft("entity.allay.item_taken")
        private val FIRE_CHARGE_USE = minecraft("item.firecharge.use")
        private val FLINT_AND_STEEL_USE = minecraft("item.flintandsteel.use")

        private val CUSTOM_NAME = minecraft("custom_name")
        private val BUCKET_ENTITY_DATA = minecraft("bucket_entity_data")
        private val SALMON_SIZE = minecraft("salmon/size")
        private val TROPICAL_FISH_PATTERN = minecraft("tropical_fish/pattern")
        private val TROPICAL_FISH_BASE_COLOR = minecraft("tropical_fish/base_color")
        private val TROPICAL_FISH_PATTERN_COLOR = minecraft("tropical_fish/pattern_color")
        private val AXOLOTL_VARIANT = minecraft("axolotl/variant")
        private val SULFUR_CUBE_CONTENT = minecraft("sulfur_cube_content")
        private val SUSPICIOUS_STEW_EFFECTS = minecraft("suspicious_stew_effects")
        private val DAMAGE = minecraft("damage")
        private val DYE = minecraft("dye")
        private val REPAIRABLE = minecraft("repairable")

        private val SHEARING = listOf(EquipmentSlots.MAIN_HAND, EquipmentSlots.OFF_HAND, EquipmentSlots.FEET, EquipmentSlots.LEGS, EquipmentSlots.CHEST, EquipmentSlots.HEAD, EquipmentSlots.BODY, EquipmentSlots.SADDLE)

        /** Flower table. */
        private val FLOWERS: Map<ResourceLocation, Pair<ResourceLocation, Int>> = HashMap<ResourceLocation, Pair<ResourceLocation, Int>>().apply {
            fun put(effect: String, ticks: Int, vararg items: String) = items.forEach { this[minecraft(it)] = Pair(minecraft(effect), ticks) }
            put("saturation", 7, "dandelion", "golden_dandelion", "blue_orchid")
            put("night_vision", 100, "torchflower", "poppy")
            put("fire_resistance", 60, "allium")
            put("blindness", 220, "azure_bluet", "open_eyeblossom")
            put("weakness", 140, "red_tulip", "orange_tulip", "white_tulip", "pink_tulip")
            put("regeneration", 140, "oxeye_daisy")
            put("jump_boost", 100, "cornflower")
            put("wither", 140, "wither_rose")
            put("poison", 220, "lily_of_the_valley")
            put("nausea", 140, "closed_eyeblossom")
        }
    }
}
