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

package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.latch.SimpleLatch
import java.util.Random
import java.util.UUID
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.EntityTestUtil
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.AreaEffectCloud
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.InteractionEntity
import org.libreblock.data.entities.entities.animal.Axolotl
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.animal.Cat
import org.libreblock.data.entities.entities.animal.Chicken
import org.libreblock.data.entities.entities.animal.Cow
import org.libreblock.data.entities.entities.animal.Goat
import org.libreblock.data.entities.entities.animal.Mooshroom
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.animal.Rabbit
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.Wolf
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.water.Dolphin
import org.libreblock.data.entities.entities.animal.water.Salmon
import org.libreblock.data.entities.entities.animal.water.TropicalFish
import org.libreblock.data.entities.entities.animal.water.ZombieNautilus
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.display.BlockDisplayEntity
import org.libreblock.data.entities.entities.display.ItemDisplayEntity
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.entities.entities.monster.Vex
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.monster.ZombieVillager
import org.libreblock.data.entities.entities.monster.raid.Witch
import org.libreblock.data.entities.entities.npc.villager.data.VillagerData
import org.libreblock.data.entities.entities.projectile.Arrow
import org.libreblock.data.entities.entities.projectile.FireworkRocketEntity
import org.libreblock.data.entities.entities.projectile.SmallFireball
import org.libreblock.data.entities.entities.projectile.ThrownEyeOfEnder
import org.libreblock.data.entities.entities.vehicle.ChestMinecart
import org.libreblock.data.entities.entities.vehicle.FurnaceMinecart
import org.libreblock.data.entities.entities.vehicle.HopperMinecart
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.variants.CatVariant
import org.libreblock.data.registries.entities.variants.FrogVariant
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.entities.variants.WolfVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.data.registries.registries.VanillaRegistries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.buffer
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.entity.EntityAttributesS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityDataS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class EntityMetadataTest {
    private val session: PlaySession = PlayPacketTestUtil.session().also { session ->
        session.registries.entityDataTypes.initialize(listOf(
            "BYTE", "VAR_INT", "LONG", "FLOAT", "STRING", "TEXT_COMPONENT", "OPTIONAL_TEXT_COMPONENT", "ITEM_STACK", "BOOLEAN", "ROTATION",
            "VEC3I", "OPTIONAL_VEC3I", "DIRECTION", "OPTIONAL_UUID", "BLOCK_STATE", "OPTIONAL_BLOCK_STATE", "PARTICLE", "PARTICLES", "VILLAGER_DATA", "OPTIONAL_INTEGER",
            "POSE", "CAT_VARIANT", "CAT_SOUND_VARIANT", "COW_VARIANT", "COW_SOUND_VARIANT", "WOLF_VARIANT", "WOLF_SOUND_VARIANT", "FROG_VARIANT", "PIG_VARIANT", "PIG_SOUND_VARIANT",
            "CHICKEN_VARIANT", "CHICKEN_SOUND_VARIANT", "ZOMBIE_NAUTILUS_VARIANT", "OPTIONAL_GLOBAL_POSITION", "MOTIF", "SNIFFER_STATE", "ARMADILLO_STATE", "COPPER_GOLEM_STATE", "COPPER_OXIDATION_STATE", "VEC3F",
            "QUATERNIONF", "RESOLVABLE_PROFILE", "MAIN_ARM", "DYE_COLOR",
        ))
        EntityDataLayout.load(session.registries)
        session.registries.attribute.addItem(MinecraftAttributes.SCALE.identifier, 30)
        session.registries.particleType.add(40, ParticleType(minecraft("current_down")))
        session.registries.particleType.add(41, ParticleType(minecraft("bubble_column_up")))
        session.registries.particleType.add(42, ParticleType(minecraft("item")))
        session.registries.particleType.add(43, ParticleType(minecraft("flame")))
        session.registries.particleType.add(31, ParticleType(minecraft("entity_effect")))
        session.registries.catVariants.add(1, CatVariant.deserialize(null, minecraft("black"), mapOf("asset_id" to "minecraft:entity/cat/black")))
        session.registries.motif.add(0, Motif(minecraft("alban"), 1, 1))
        session.registries.motif.add(5, Motif(minecraft("kebab"), 1, 1))
    }

    private fun entries(hex: String) = buffer(session, hex).readEntityDataEntries()
    private fun entry(hex: String) = entries("$hex FF").single()
    private fun entryError(hex: String) = assertThrows(Throwable::class.java) { entry(hex) }

    fun `packet body`() {
        val buffer = buffer(session, "2A FF")
        assertEquals(buffer.readEntityId(), 42)
        assertTrue(buffer.readEntityDataEntries().isEmpty())
        assertEquals(buffer.offset, buffer.size)
    }

    fun `entity fields`() {
        assertEquals(entry("00 00 21").value, 0x21.toByte())
        assertEquals(entry("01 01 AC 02").value, 300)
        assertEquals(entry("02 06 01 08 00 03 42 6F 62").value.toString(), TextComponent("Bob").toString())
        assertNull(entry("02 06 00").value)
        val bed = entry("0E 0B 01 00 00 00 7F FF FF F0 40").value as BlockPosition
        assertEquals(listOf(bed.x, bed.y, bed.z), listOf(1, 64, -1))
        assertEquals(entry("0A 11 00").value, emptyList<Any>())
    }

    fun `string tag text is literal`() {
        fun name(text: String) = text.toByteArray().let { utf -> entry("02 06 01 08 %04X".format(utf.size) + utf.joinToString("") { "%02X".format(it) }) }.value as ChatComponent
        assertEquals(name("{\"text\":\"x\",\"color\":\"red\"}").toString(), TextComponent("{\"text\":\"x\",\"color\":\"red\"}").toString())
        assertEquals(name("\"Bob\"").message, "\"Bob\"")
        assertEquals(name("[\"a\"]").message, "[\"a\"]")
        entryError("02 06 01 03 00 00 00 05")
        entryError("02 06 01 01 01")
    }

    fun `nbt depth`() {
        // Root compound plus levels - 1 nested containers: each compound holds `text` and an `extra` list of the next level.
        fun compound(levels: Int): List<Byte> = buildList {
            addAll(bytes("08 00 04 74 65 78 74 00 01 61").toList())
            if (levels > 1) {
                addAll(bytes("09 00 05 65 78 74 72 61").toList())
                addAll(bytes(if (levels == 2) "08 00 00 00 01 00 01 61" else "0A 00 00 00 01").toList())
                if (levels > 2) addAll(compound(levels - 2))
            }
            add(0)
        }
        fun entry(levels: Int) = bytes("02 06 01 0A") + compound(levels).toByteArray() + bytes("FF")
        PlayInByteBuffer(entry(512), session).readEntityDataEntries()
        assertThrows(Throwable::class.java) { PlayInByteBuffer(entry(513), session).readEntityDataEntries() }

        entryError("09 22 00 01 01 03 78 3A 79 01 00")
        fun painting(levels: Int) = buildList<Byte> {
            addAll(listOf(0x09, 0x22, 0x00, 0x01, 0x01, 0x03, 0x78, 0x3A, 0x79, 0x01).map { it.toByte() })
            add(0x0A)
            repeat(levels - 1) { add(0x0A); add(0); add(0) }
            repeat(levels) { add(0) }
            add(0); add(0xFF.toByte())
        }.toByteArray()
        assertThrows(Throwable::class.java) { PlayInByteBuffer(painting(513), session).readEntityDataEntries() }
    }

    fun `entity spawn metadata`() {
        val buffer = buffer(session, "AC 02 14 08 01 15 12 02 05 03 FF")
        assertEquals(buffer.readEntityId(), 300)
        val data = buffer.readEntityData()
        assertEquals(data[20], true)
        assertEquals((data[21] as VillagerData).level, 3)
        val zombie = buffer(session, "07 13 08 01 FF")
        zombie.readEntityId()
        assertEquals(zombie.readEntityData()[19], true)
    }

    fun `anger time`() {
        assertEquals(entry("13 02 E8 07").value, 1000L)
        assertEquals(entry("13 02 FF FF FF FF FF FF FF FF FF 01").value, -1L)
    }

    fun `painting variant`() {
        assertEquals(entry("14 15 01").value, session.registries.catVariants[1])
        assertEquals((entry("09 22 06").value as Motif).identifier, minecraft("kebab"))
        val inline = entry("09 22 00 02 01 03 78 3A 79 01 08 00 01 54 00").value as Motif
        assertEquals(listOf(inline.identifier.toString(), inline.width, inline.height), listOf("x:y", 2, 1))
        assertEquals((entry("09 22 00 01 01 04 3A 66 6F 6F 00 00").value as Motif).identifier, minecraft("foo"))
    }

    fun `resolvable profile`() {
        val default = entry("11 29 00 00 00 00 00 00 00 00").value as Map<*, *>
        assertEquals(default["profile_kind"], 0)
        assertNull(default["username"])
        assertNull(default["uuid"])
        assertEquals(default["properties"], emptyList<Any>())

        val steve = entry("11 29 00 01 05 53 74 65 76 65 00 00 00 00 00 00").value as Map<*, *>
        assertEquals(steve["username"], "Steve")
        assertNull(steve["uuid"])

        val uuid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")
        val onlyUUID = entry("11 29 00 00 01 00 11 22 33 44 55 66 77 88 99 AA BB CC DD EE FF 00 00 00 00 00").value as Map<*, *>
        assertNull(onlyUUID["username"])
        assertEquals(onlyUUID["uuid"], uuid)

        val both = entry("11 29 00 01 05 53 74 65 76 65 01 00 11 22 33 44 55 66 77 88 99 AA BB CC DD EE FF 00 00 00 00 00").value as Map<*, *>
        assertEquals(both["username"], "Steve")
        assertEquals(both["uuid"], uuid)

        val slim = entry("11 29 00 00 00 00 00 00 00 01 01").value as Map<*, *>
        assertEquals(slim["model"], true)
        entryError("11 29 00 00 00 00 01 06 2E 2E 3A 66 6F 6F 00 00 00")
        val negative = entry("11 29 00 00 00 FF FF FF FF 0F 00 00 00 01 01").value as Map<*, *>
        assertEquals(negative["properties"], emptyList<Any>())
        assertEquals(negative["model"], true)
    }

    fun `simple fields`() {
        assertEquals(entry("13 13 03").value, 2)
        assertEquals(entry("18 00 09").value, 9.toByte())
        assertEquals(entry("0D 04 06 73 61 79 20 68 69").value, "say hi")
        assertEquals(entry("14 0D 01 00 11 22 33 44 55 66 77 88 99 AA BB CC DD EE FF").value, UUID.fromString("00112233-4455-6677-8899-aabbccddeeff"))
        assertNull(entry("14 0D 00").value)
    }

    fun `item stacks`() {
        val stack = entry("08 07 01 01 00 00").value as ItemStack
        assertEquals(stack.count, 1)
        assertEquals(stack.item, session.registries.item[1])
        assertNull(entry("08 07 00").value)
        assertNull(entry("08 07 01 00 00 00").value)
    }

    fun `strings`() {
        entryError("0D 04 FE FF 05")
        entryError("0D 04 FF FF FF FF 0F")
        val long = ByteArray(6 + 98301) { 0 }
        long[0] = 0x0D
        long[1] = 0x04
        long[2] = 0xFD.toByte()
        long[3] = 0xFF.toByte()
        long[4] = 0x05
        for (i in 0 until 32767) {
            long[5 + i * 3] = 0xE2.toByte()
            long[6 + i * 3] = 0x82.toByte()
            long[7 + i * 3] = 0xAC.toByte()
        }
        long[long.lastIndex] = 0xFF.toByte()
        val buffer = PlayInByteBuffer(long, session)
        assertEquals((buffer.readEntityDataEntries().single().value as String).length, 32767)
        entryError("0D 04 80 80 02" + " 61".repeat(32768))
        entryError("0D 04 80 80 04" + " F0 9F 98 80".repeat(16384))
    }

    fun `block states`() {
        val state = session.registries.blockState[1]!!
        val read = entry("17 0E 01").value as BlockState
        assertEquals(read, state)
        entryError("17 0E FF FF FF FF 07")
        assertNull(entry("0B 0F 00").value)
        assertTrue(entry("0B 0F 01").value != null)
    }

    fun `display fields`() {
        assertEquals(entry("0C 27 40 00 00 00 3F 80 00 00 3F 00 00 00").value, Vec3f(2.0f, 1.0f, 0.5f))
        assertEquals(entry("0D 28 3F 80 00 00 40 00 00 00 40 40 00 00 40 80 00 00").value, Vec4f(1.0f, 2.0f, 3.0f, 4.0f))
        assertEquals(entry("10 01 F0 FF FF FF 0F").value, -16)
    }

    fun `particles`() {
        val current = entry("0A 10 28 3F 00 00 00").value as CodecParticleData
        assertEquals(current.values["radius"], 0.5f)
        val bubble = entry("0A 10 29 3E 80 00 00").value as CodecParticleData
        assertEquals(bubble.values["pop_chance"], 0.25f)
        val item = entry("0A 10 2A 01 01 00 00").value as ItemParticleData
        assertEquals(item.stack!!.count, 1)
        entryError("0A 10 2A 01 00 00 00")
        entryError("0A 10 2A 00 01 00 00")
        assertEquals((entry("0A 10 2A 01 FF FF FF FF 0F 00 00").value as ItemParticleData).template.count, -1)
        assertEquals((entry("0A 11 01 29 3E 80 00 00").value as List<*>).size, 1)
        entryError("0A 11 FF FF FF FF 0F")
    }

    fun `enums`() {
        assertEquals(entry("06 14 12").value, Poses.STANDING)
        assertEquals(entry("10 0C 06").value, Directions.DOWN)
        assertEquals(entry("10 0C FF FF FF FF 0F").value, Directions.EAST)
        assertEquals(entry("10 26 07").value, 3)
        assertEquals(entry("08 2B 0E").value, 14)
        assertEquals(entry("08 2B 10").value, 0)
        assertEquals(entry("08 2B FF FF FF FF 0F").value, 0)
        assertEquals(entry("0F 2A 01").value, 1)
        assertEquals(entry("0F 2A 02").value, 0)
        val rotations = entry("10 09 00 00 00 00 42 B4 00 00 00 00 00 00").value as Vec3f
        assertEquals(listOf(rotations.x, rotations.y, rotations.z), listOf(0.0f, 90.0f, 0.0f))
        val wrapped = entry("10 09 43 C8 00 00 C3 C8 00 00 00 00 00 00").value as Vec3f
        assertEquals(listOf(wrapped.x, wrapped.y, wrapped.z), listOf(40.0f, -40.0f, 0.0f))
        assertNull(entry("10 0F 00").value)
    }

    fun `unknown serializer`() {
        entryError("00 2C 00")
    }

    fun `layout`() {
        val pig = EntityDataLayout.serializers(minecraft("pig"))!!
        assertEquals(pig.size, 21)
        assertEquals(pig[18], 1)
        assertEquals(pig[19], 28)
        assertEquals(pig[20], 29)
        assertEquals(EntityDataLayout.serializers(minecraft("zombie"))!!.size, 20)
        assertEquals(EntityDataLayout.serializers(minecraft("zombie_villager"))!!.size, 23)
        assertEquals(EntityDataLayout.serializers(minecraft("frostbite"))!!.size, 20)
        assertEquals(EntityDataLayout.serializers(minecraft("ice_ball"))!!.size, 9)
    }

    fun `spawns every registry entity type`() {
        val missing = session.registries.entityType.mapNotNull { type ->
            if (type.identifier == minecraft("player")) return@mapNotNull null
            if (EntityDataLayout.serializers(type.identifier) == null) return@mapNotNull null
            val built = type.build(session, Vec3d.EMPTY, EntityRotation.EMPTY, null, UUID.randomUUID())
            if (built == null) type.identifier else null
        }
        assertEquals(missing.joinToString("\n"), "")
    }

    fun `applies to entities`() {
        val sheep = EntityTestUtil.createEntity(session, Sheep)!!
        sheep.data[18] = DyeColors.RED.ordinal.toByte()
        assertEquals(sheep.color, DyeColors.RED.rgb)
        assertFalse(sheep.isSheared)
        sheep.data[18] = 0x10.toByte()
        assertTrue(sheep.isSheared)
        sheep.data[16] = true
        assertTrue(sheep.isBaby)
        sheep.data[6] = Poses.SLEEPING
        assertEquals(sheep.pose, Poses.SLEEPING)
        sheep.data[2] = TextComponent("Bob")
        assertEquals(sheep.customName.toString(), TextComponent("Bob").toString())

        val zombie = EntityTestUtil.createEntity(session, Zombie)!!
        assertEquals(zombie.health, 1.0)
        zombie.data[19] = true
        assertTrue(zombie.isConvertingToFrostbite)

        val frame = EntityTestUtil.createEntity(session, ItemFrame)!!
        frame.data[8] = Directions.EAST
        frame.data[10] = 5
        val stack = ItemStackUtil.of(session.registries.item[1]!!)!!
        frame.data[9] = stack
        assertEquals(frame.facing, Directions.EAST)
        assertEquals(frame.itemRotation, 5)
        assertEquals(frame.item, stack)
    }

    fun `packed variants`() {
        val horse = EntityTestUtil.createEntity(session, Horse)!!
        horse.data[19] = 0x0203
        assertEquals(horse.color, Horse.HorseColors.BROWN)
        assertEquals(horse.markings, Horse.HorseMarkings.WHITE_FIELD)
        horse.data[19] = 7
        assertEquals(horse.color, Horse.HorseColors.WHITE)
        assertEquals(horse.markings, Horse.HorseMarkings.NONE)

        val fish = EntityTestUtil.createEntity(session, TropicalFish)!!
        fish.data[17] = 0x0E010101
        assertEquals(fish.variant, TropicalFish.TropicalFishVariants.STRIPEY)
        assertEquals(fish.baseColor, DyeColors.ORANGE)
        assertEquals(fish.patternColor, DyeColors.RED)
        fish.data[17] = 0x0100
        assertEquals(fish.variant, TropicalFish.TropicalFishVariants.SUN_STREAK)
        fish.data[17] = 1
        assertEquals(fish.variant, TropicalFish.TropicalFishVariants.FLOPPER)
        fish.data[17] = 0x0601
        assertEquals(fish.variant, TropicalFish.TropicalFishVariants.KOB)
        fish.data[17] = 0x0102
        assertEquals(fish.variant, TropicalFish.TropicalFishVariants.KOB)
        fish.data[17] = 0x0E010002
        assertEquals(fish.variant, TropicalFish.TropicalFishVariants.KOB)

        val rabbit = EntityTestUtil.createEntity(session, Rabbit)!!
        rabbit.data[18] = 99
        assertEquals(rabbit.variant, Rabbit.RabbitVariants.CAERBANNOG)
        rabbit.data[18] = 6
        assertEquals(rabbit.variant, Rabbit.RabbitVariants.BROWN)
        rabbit.data[18] = 5
        assertEquals(rabbit.variant, Rabbit.RabbitVariants.SALT)
    }

    fun `furnace minecart own block is lit while fueled`() {
        val furnace = session.registries.block[minecraft("furnace")]!!.states.default
        val lit = furnace.properties.keys.first { it.name == "lit" }
        val cart = EntityTestUtil.createEntity(session, FurnaceMinecart)!!
        assertEquals(cart.blockId, furnace)
        cart.data[13] = true
        assertEquals(cart.blockId, furnace.withProperties(lit to true))
        val custom = session.registries.block[minecraft("smoker")]!!.states.default
        cart.data[11] = custom
        assertEquals(cart.blockId, custom)
        cart.data[11] = furnace
        assertEquals(cart.blockId, furnace)
    }

    fun `zombie villager defaults to a random profession`() {
        val zombie = EntityTestUtil.createEntity(session, ZombieVillager)!!
        val professions = session.registries.villagerProfession.toList()
        zombie.random = Random(0)
        val data = zombie.villagerData!!
        assertEquals(listOf(data.type, data.profession, data.level), listOf(minecraft("plains"), professions[Random(0).nextInt(professions.size)], 1))
    }

    fun `variant defaults and serializer validation`() {
        val regs = session.registries
        val mob = MobVariant(minecraft("entry"), mapOf("asset_id" to "minecraft:entity/test"))
        regs.catVariants.add(0, CatVariant.deserialize(null, minecraft("entry"), mapOf("asset_id" to "minecraft:entity/test")))
        regs.frogVariants.add(0, FrogVariant(minecraft("entry"), mapOf("asset_id" to "minecraft:entity/test")))
        for (registry in listOf(regs.cowVariants, regs.pigVariants, regs.chickenVariants, regs.zombieNautilusVariants)) registry.add(0, mob)
        regs.wolfVariants.add(0, WolfVariant(minecraft("entry"), emptyMap()))
        for (name in listOf("cat", "cow", "wolf", "pig", "chicken")) regs.synced[minecraft("${name}_sound_variant")] = listOf(minecraft("classic") to null)
        for (id in 21..32) {
            assertEquals(entry("00 ${id.toString(16)} 00").serializer, id)
            entryError("00 ${id.toString(16)} 63")
        }
        assertEquals(EntityTestUtil.createEntity(session, Chicken)!!.variant, mob)
        assertEquals(EntityTestUtil.createEntity(session, Cow)!!.cowVariant, mob)
        assertEquals(EntityTestUtil.createEntity(session, Pig)!!.variant, mob)
        assertEquals(EntityTestUtil.createEntity(session, Wolf)!!.variant?.identifier, minecraft("entry"))
        val nautilus = ZombieNautilus(session, EntityType(ZombieNautilus.identifier, null, 0.6f, 0.6f, factory = ZombieNautilus), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        assertEquals(nautilus.variantEntry, mob)
        regs.synced[minecraft("cow_sound_variant")] = listOf(minecraft("entry") to null, minecraft("classic") to null)
        assertEquals(EntityTestUtil.createEntity(session, Cow)!!.soundVariant, minecraft("classic"))
        regs.synced[minecraft("cow_sound_variant")] = listOf(minecraft("entry") to null)
        assertEquals(EntityTestUtil.createEntity(session, Cow)!!.soundVariant, minecraft("entry"))
        assertEquals(EntityTestUtil.createEntity(session, Chicken)!!.soundVariant, minecraft("classic"))
        assertEquals(EntityTestUtil.createEntity(session, Wolf)!!.soundVariant, minecraft("classic"))
        assertEquals(EntityTestUtil.createEntity(session, Cat)!!.soundVariant, minecraft("classic"))
        assertEquals(EntityTestUtil.createEntity(session, Pig)!!.soundVariant, minecraft("classic"))
    }

    fun `empty item metadata stays empty`() {
        val entities = listOf(EntityTestUtil.createEntity(session, FireworkRocketEntity)!!, EntityTestUtil.createEntity(session, SmallFireball)!!, EntityTestUtil.createEntity(session, ThrownEyeOfEnder)!!)
        fun item(entity: Entity) = when (entity) {
            is FireworkRocketEntity -> entity.fireworkItem
            is SmallFireball -> entity.item
            is ThrownEyeOfEnder -> entity.item
            else -> null
        }
        for (entity in entities) {
            entity.init()
            assertTrue(item(entity) != null)
            entity.data[8] = null
            assertNull(item(entity))
        }
    }

    fun `serializer ids`() {
        for (id in 0..43) assertTrue(session.registries.entityDataTypes[id] != null, "serializer $id")
        assertNull(session.registries.entityDataTypes[44])
    }

    fun `field defaults`() {
        val sheep = EntityTestUtil.createEntity(session, Sheep)!!
        assertEquals(sheep.color, DyeColors.WHITE.rgb)
        assertFalse(sheep.isSheared)

        val goat = EntityTestUtil.createEntity(session, Goat)!!
        assertTrue(goat.hasLeftHorn)
        assertTrue(goat.hasRightHorn)

        val bee = EntityTestUtil.createEntity(session, Bee)!!
        assertEquals(bee.angerEnd, -1L)

        val wolf = EntityTestUtil.createEntity(session, Wolf)!!
        assertEquals(wolf.angerTime, -1L)
        wolf.data[22] = 5_000_000_000L
        assertEquals(wolf.angerTime, 5_000_000_000L)

        val cat = EntityTestUtil.createEntity(session, Cat)!!
        assertEquals(cat.variant?.identifier, minecraft("black"))

        val mooshroom = EntityTestUtil.createEntity(session, Mooshroom)!!
        assertEquals(mooshroom.variant, Mooshroom.MooshroomVariants.RED)
        mooshroom.data[18] = 1
        assertEquals(mooshroom.variant, Mooshroom.MooshroomVariants.BROWN)
        mooshroom.data[18] = 9
        assertEquals(mooshroom.variant, Mooshroom.MooshroomVariants.BROWN)

        val parrot = EntityTestUtil.createEntity(session, Parrot)!!
        parrot.data[20] = 9
        assertEquals(parrot.variant, Parrot.ParrotVariants.GREY)

        val llama = EntityTestUtil.createEntity(session, Llama)!!
        llama.data[21] = 9
        assertEquals(llama.variant, Llama.LlamaVariant.GRAY)

        val shulker = EntityTestUtil.createEntity(session, Shulker)!!
        assertEquals(shulker.attachmentFace, Directions.DOWN)
        shulker.data[18] = -1
        assertEquals(shulker.color, DyeColors.WHITE.rgb)
        shulker.data[18] = 10
        assertEquals(shulker.color, DyeColors.PURPLE.rgb)
        shulker.data[18] = 16
        assertNull(shulker.color)

        val tnt = EntityTestUtil.createEntity(session, PrimedTNT)!!
        assertEquals(tnt.blockState?.block?.identifier, minecraft("tnt"))
        tnt.data[9] = session.registries.blockState.forceGet(1)!!
        assertEquals(tnt.blockState, session.registries.blockState[1])

        val witch = EntityTestUtil.createEntity(session, Witch)!!
        assertFalse(witch.isAggressive)
        witch.data[15] = 0x04.toByte()
        assertTrue(witch.isAggressive)

        val arrow = EntityTestUtil.createEntity(session, Arrow)!!
        assertEquals(arrow.effectColor, -1)

        val salmon = EntityTestUtil.createEntity(session, Salmon)!!
        assertEquals(salmon.size, 1)
        salmon.data[17] = 9
        assertEquals(salmon.size, 2)

        val sniffer = EntityTestUtil.createEntity(session, Sniffer)!!
        assertEquals(sniffer.state, Sniffer.States.IDLE)
        sniffer.data[18] = 99
        assertEquals(sniffer.state, Sniffer.States.IDLE)
        sniffer.data[18] = Sniffer.States.DIGGING
        assertEquals(sniffer.state, Sniffer.States.DIGGING)

        val dragon = EntityTestUtil.createEntity(session, EnderDragon)!!
        dragon.data[16] = 99
        assertEquals(dragon.phase, EnderDragon.DragonPhases.HOLDING)

        val frame = EntityTestUtil.createEntity(session, ItemFrame)!!
        assertEquals(frame.facing, Directions.SOUTH)

        val chest = EntityTestUtil.createEntity(session, ChestMinecart)!!
        assertEquals(chest.blockId, session.registries.block[minecraft("chest")]?.states?.default)
        val hopper = EntityTestUtil.createEntity(session, HopperMinecart)!!
        assertEquals(hopper.blockId, session.registries.block[minecraft("hopper")]?.states?.default)

        val cloud = EntityTestUtil.createEntity(session, AreaEffectCloud)!!
        assertEquals(cloud.radius, 3.0f)
        assertFalse(cloud.isWaiting)
        assertEquals((cloud.particle as CodecParticleData).values["color"], -1)

        val rocket = EntityTestUtil.createEntity(session, FireworkRocketEntity)!!
        assertEquals(rocket.fireworkItem?.item?.identifier, minecraft("firework_rocket"))

        val interaction = EntityTestUtil.createEntity(session, InteractionEntity)!!
        assertEquals(interaction.width, 1.0f)
        assertEquals(interaction.height, 1.0f)
        assertFalse(interaction.isResponsive)

        val falling = EntityTestUtil.createEntity(session, FallingBlockEntity)!!
        assertEquals(listOf(falling.spawnPosition.x, falling.spawnPosition.y, falling.spawnPosition.z), listOf(0, 0, 0))

        assertEquals(EntityTestUtil.createEntity(session, ExperienceOrb)!!.count, 0)

        val crystal = EntityTestUtil.createEntity(session, EndCrystal)!!
        assertNull(crystal.beamTarget)
        assertTrue(crystal.showBottom)

        assertEquals(EntityTestUtil.createEntity(session, Axolotl)!!.airSupply, 6000)
        assertEquals(EntityTestUtil.createEntity(session, Dolphin)!!.airSupply, 4800)
        assertEquals(EntityTestUtil.createEntity(session, Painting)!!.motif?.identifier, minecraft("alban"))
    }

    fun `display fields apply`() {
        val block = EntityTestUtil.createEntity(session, BlockDisplayEntity)!!.apply { init() }
        assertEquals(block.translation, Vec3f(0.0f, 0.0f, 0.0f))
        assertEquals(block.scale, Vec3f(1.0f, 1.0f, 1.0f))
        assertEquals(block.leftRotation, Vec4f(0.0f, 0.0f, 0.0f, 1.0f))
        assertEquals(block.rightRotation, Vec4f(0.0f, 0.0f, 0.0f, 1.0f))
        assertEquals(block.billboard, 0)
        assertEquals(block.brightness, -1)
        assertEquals(block.viewRange, 1.0f)
        assertEquals(block.shadowRadius, 0.0f)
        assertEquals(block.shadowStrength, 1.0f)
        assertEquals(block.cullingWidth, 0.0f)
        assertEquals(block.cullingHeight, 0.0f)
        assertEquals(block.glowColorOverride, -1)
        block.data[23] = 1
        assertEquals(block.blockState, session.registries.blockState[1])
        assertNull(block.shownBlockState)
        block.tick()
        assertEquals(block.shownBlockState, session.registries.blockState[1])

        val item = EntityTestUtil.createEntity(session, ItemDisplayEntity)!!.apply { init() }
        assertNull(item.item)
        assertEquals(item.displayContext, 0)
        val stack = ItemStackUtil.of(session.registries.item[1]!!)!!
        item.data[23] = stack
        item.data[24] = 9.toByte()
        assertEquals(item.item?.item?.identifier, session.registries.item[1]?.identifier)
        assertEquals(item.displayContext, 9)
        assertNull(item.shownItem)
        item.tick()
        assertEquals(item.shownItem, stack)
        assertEquals(item.shownDisplayContext, 9)

        val text = EntityTestUtil.createEntity(session, TextDisplayEntity)!!.apply { init() }
        assertSame(text.text, ChatComponent.EMPTY)
        assertEquals(text.lineWidth, 200)
        assertEquals(text.backgroundColor, 0x40000000)
        assertEquals(text.textOpacity, 255)
        assertEquals(text.flags, 0)
        text.data[23] = TextComponent("T")
        text.data[26] = 200.toByte()
        text.data[27] = 0x18.toByte()
        assertEquals(text.text.toString(), TextComponent("T").toString())
        assertEquals(text.textOpacity, 200)
        assertEquals(text.flags, 0x18)
    }

    fun `fields apply to item entities`() {
        val entity = EntityTestUtil.createEntity(session, ItemEntity)!!
        val stack = ItemStackUtil.of(session.registries.item[1]!!)!!
        entity.data[8] = stack
        assertEquals(entity.stack, stack)

        val orb = EntityTestUtil.createEntity(session, ExperienceOrb)!!
        orb.data[8] = 7
        assertEquals(orb.count, 7)

        val arrow = EntityTestUtil.createEntity(session, Arrow)!!
        arrow.data[10] = true
        assertTrue(arrow.isInGround)

        val interaction = EntityTestUtil.createEntity(session, InteractionEntity)!!
        interaction.data[10] = true
        assertTrue(interaction.isResponsive)
    }

    fun `packet validates field layouts`() {
        val pig = EntityTestUtil.createEntity(session, Pig)!!
        session.world.entities.add(5, UUID.randomUUID(), pig)
        assertThrows(Throwable::class.java) { buffer(session, "05 15 01 00 FF").let(::EntityDataS2CP).handle(session) }
        assertThrows(Throwable::class.java) { buffer(session, "05 12 08 01 FF").let(::EntityDataS2CP).handle(session) }
        val valid = buffer(session, "05 12 01 00 FF").let(::EntityDataS2CP)
        valid.handle(session)
    }

    fun `packet applies entries in order`() {
        // The last repeated index wins, and the earlier entries are applied before a bad one.
        val packet = buffer(session, "2A 00 00 01 00 00 02 FF").let(::EntityDataS2CP)
        assertEquals(packet.data[0], 0x02.toByte())
        assertEquals(packet.entries.size, 2)
    }

    fun `data packets rebuild the bounding box`() {
        fun <T : Entity> spawn(factory: EntityFactory<T>, id: Int, position: Vec3d = Vec3d(0.5, 64.0, 0.5)) = EntityTestUtil.createEntity(session, factory)!!.also {
            it.init()
            it.forceTeleport(position)
            session.world.entities.add(id, UUID.randomUUID(), it)
        }
        fun send(id: Int, entry: String) = buffer(session, "%02X $entry FF".format(id)).let(::EntityDataS2CP).handle(session)
        fun AABB.size() = Vec3d(max.x - min.x, max.y - min.y, max.z - min.z)

        val zombie = spawn(Zombie, 70)
        send(70, "06 14 02")
        assertEquals(zombie.physics.aabb!!.size(), Vec3d(0.2f.toDouble(), 0.2f.toDouble(), 0.2f.toDouble()))

        val stand = spawn(ArmorStand, 71)
        send(71, "0F 00 01")
        assertEquals(stand.physics.aabb!!.size().y, 0.9875f.toDouble())

        val cloud = spawn(AreaEffectCloud, 72)
        send(72, "08 03 3F800000")
        assertEquals(cloud.physics.aabb!!.size().x, 2.0)

        val frame = spawn(ItemFrame, 73, Vec3d(3.2, 64.7, -1.4))
        send(73, "08 0C 01")
        assertEquals(frame.physics.aabb!!.size().y, 0.0625)
        assertEquals(frame.physics.position, Vec3d(3.5, 64.03125, -1.5))
    }

    fun `renaming a vex does not apply its pending scale before a tick`() {
        val type = VanillaRegistries.load(Versions["26.4"]!!, SimpleLatch(0)).entityType[Vex.identifier]!!
        val vex = Vex.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        vex.init()
        session.world.entities.add(74, UUID.randomUUID(), vex)
        val oldBox = vex.physics.aabb

        EntityAttributesS2CP(buffer(session, "4A 01 1E 4000000000000000 00")).handle(session)
        assertEquals(vex.attributes[MinecraftAttributes.SCALE], 2.0)
        assertEquals(vex.physics.aabb, oldBox)

        EntityDataS2CP(buffer(session, "4A 02 06 01 08 00 0A 53697A652070726F6265 03 08 01 FF")).handle(session)
        assertEquals(vex.customName?.message, "Size probe")
        assertEquals(vex.physics.aabb, oldBox)
        assertEquals(vex.dimensions.y, 0.8f)
        assertEquals(vex.eyeHeight, 0.51875f)

        vex.forceTick()
        val box = vex.physics.aabb!!
        assertEquals(box.max.y - box.min.y, 1.6f.toDouble())
        assertEquals(vex.eyeHeight, 1.0375f)
    }

    fun `baby metadata refreshes dimensions with the current scale`() {
        val type = VanillaRegistries.load(Versions["26.4"]!!, SimpleLatch(0)).entityType[Cow.identifier]!!
        val cow = Cow.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        cow.init()
        session.world.entities.add(75, UUID.randomUUID(), cow)
        val adultBox = cow.physics.aabb

        EntityAttributesS2CP(buffer(session, "4B 01 1E 4000000000000000 00")).handle(session)
        assertEquals(cow.physics.aabb, adultBox)
        assertEquals(cow.eyeHeight, 1.3f)

        EntityDataS2CP(buffer(session, "4B 10 08 01 FF")).handle(session)
        assertTrue(cow.isBaby)
        assertEquals(cow.physics.aabb, adultBox)
        assertEquals(cow.eyeHeight, 1.38f)

        EntityAttributesS2CP(buffer(session, "4B 01 1E 3FF0000000000000 00")).handle(session)
        assertEquals(cow.physics.aabb, adultBox)
        cow.forceTick()
        val babyBox = cow.physics.aabb!!
        assertEquals(babyBox.max.y - babyBox.min.y, 0.7f.toDouble())
        assertEquals(cow.eyeHeight, 0.69f)
    }
}
