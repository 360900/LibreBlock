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

package org.libreblock.data.registries.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.LibreBlockSIT
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Armadillo
import org.libreblock.data.entities.entities.animal.Cow
import org.libreblock.data.entities.entities.animal.Goat
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.monster.Phantom
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.entities.entities.monster.Slime
import org.libreblock.data.entities.entities.monster.Warden
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.effects.attributes.AttributeType
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.VanillaRegistries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.math.SineTable
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

@Test(groups = ["entities"])
class EntityTypeTest {
    private val registries: Registries = run {
        LibreBlockSIT.setup()
        VanillaRegistries.load(Versions["26.4"]!!, SimpleLatch(0))
    }
    private val session: PlaySession = SessionTestUtil.createSession().also { it.registries.parent = registries }

    private fun type(name: String) = registries.entityType["minecraft:$name"]!!
    private fun build(name: String): Entity {
        val entityType = type(name)
        return entityType.build(session, Vec3d.EMPTY, EntityRotation.EMPTY, EntityData(session), UUID.randomUUID())!!
    }

    private fun <T : Entity> build(name: String, clazz: Class<T>): T = clazz.cast(build(name))

    private fun scale(entity: LivingEntity, value: Double) {
        entity.attributes.getOrCreate(MinecraftAttributes.SCALE).base = value
    }

    private fun assertSize(entity: Entity, width: Float, height: Float, eye: Float) {
        assertEquals(entity.dimensions.x, width, 0.0f)
        assertEquals(entity.dimensions.y, height, 0.0f)
        assertEquals(entity.eyeHeight, eye, 0.0f)
    }

    private fun assertBox(entity: Entity, minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double) {
        val box = entity.defaultAABB!!
        assertEquals(box.min.x, minX, 1.0E-12)
        assertEquals(box.min.y, minY, 1.0E-12)
        assertEquals(box.min.z, minZ, 1.0E-12)
        assertEquals(box.max.x, maxX, 1.0E-12)
        assertEquals(box.max.y, maxY, 1.0E-12)
        assertEquals(box.max.z, maxZ, 1.0E-12)
    }

    private fun shulker(face: Directions, peek: Byte, ticks: Int): Shulker {
        val shulker = build("shulker", Shulker::class.java)
        shulker.init()
        shulker.data[16] = face
        shulker.data[17] = peek
        repeat(ticks) { shulker.forceTick() }
        return shulker
    }

    private fun types(): List<EntityType> = (0..162).map { registries.entityType.getOrNull(it)!! }

    fun `registry indices`() {
        assertEquals(registries.entityType.size, 163)
        assertEquals(registries.entityType.getId(type("copper_golem")), 28)
        assertEquals(registries.entityType.getId(type("command_block_minecart")), 29)
        assertEquals(listOf("enderman", "endermite", "ender_dragon", "ender_pearl", "end_crystal").map { registries.entityType.getId(type(it)) }, listOf(42, 43, 44, 45, 46))
        assertEquals(listOf("ghast", "happy_ghast", "giant").map { registries.entityType.getId(type(it)) }, listOf(59, 60, 61))
        assertEquals(listOf("splash_potion", "lingering_potion").map { registries.entityType.getId(type(it)) }, listOf(110, 111))
        assertEquals(listOf("snowball", "snow_golem").map { registries.entityType.getId(type(it)) }, listOf(125, 126))
        assertEquals(listOf("player", "fishing_bobber").map { registries.entityType.getId(type(it)) }, listOf(161, 162))
    }

    fun `every type names its translation`() {
        assertEquals(type("pig").translationKey, minecraft("entity.minecraft.pig"))
        for (type in types()) assertEquals(type.translationKey, minecraft("entity.minecraft.${type.identifier.path}"))
    }

    fun `categories and fire immunity`() {
        assertEquals(type("villager").category, SpawnCategory.MISC)
        assertEquals(type("camel_husk").category, SpawnCategory.MONSTER)
        assertEquals(type("glow_squid").category, SpawnCategory.UNDERGROUND_WATER_CREATURE)
        assertEquals(type("axolotl").category, SpawnCategory.AXOLOTLS)
        assertEquals(type("nautilus").category, SpawnCategory.WATER_CREATURE)
        assertEquals(type("zoglin").fireImmunity, FireImmunity.IMMUNE)
        assertEquals(type("hoglin").fireImmunity, FireImmunity.VULNERABLE)
        assertEquals(type("happy_ghast").fireImmunity, FireImmunity.VULNERABLE)
        assertEquals(type("creaking").fireImmunity, FireImmunity.BY_STATE)
        assertEquals(type("item").fireImmunity, FireImmunity.BY_STATE)
    }

    fun `tracking and update intervals`() {
        assertEquals(type("dolphin").trackingRange, 5)
        assertEquals(type("dolphin").updateInterval, 3)
        assertEquals(type("mule").trackingRange, 8)
        assertEquals(type("donkey").trackingRange, 10)
        assertEquals(listOf("block_display", "item_display", "text_display").map { type(it).updateInterval }, listOf(1, 1, 1))
        assertEquals(type("eye_of_ender").trackingRange, 4)
        assertEquals(type("eye_of_ender").updateInterval, 4)
        assertEquals(type("fishing_bobber").trackingRange, 4)
        assertEquals(type("fishing_bobber").updateInterval, 5)
        assertEquals(type("evoker_fangs").trackingRange, 6)
        assertEquals(type("evoker_fangs").updateInterval, 2)
        assertEquals(type("cushion").trackingRange, 10)
        assertEquals(type("cushion").updateInterval, 2147483647)
        assertEquals(listOf("area_effect_cloud", "cushion", "end_crystal", "glow_item_frame", "item_frame", "leash_knot", "lightning_bolt", "painting").map { type(it).updateInterval }, List(8) { 2147483647 })
    }

    fun `velocity tracking`() {
        assertEquals(types().filter { !it.tracksVelocity }.map { it.identifier.path }.sorted(), listOf("bat", "cushion", "end_crystal", "evoker_fangs", "glow_item_frame", "item_frame", "leash_knot", "llama_spit", "painting", "player", "wither"))
        assertTrue(type("pig").tracksVelocity)
        assertTrue(type("interaction").tracksVelocity)
    }

    fun `column aggregates`() {
        val types = types()
        assertEquals(types.map { it.trackingRange }.groupingBy { it }.eachCount(), mapOf(0 to 1, 4 to 24, 5 to 2, 6 to 3, 8 to 49, 10 to 79, 16 to 3, 32 to 2))
        assertEquals(types.map { it.updateInterval }.groupingBy { it }.eachCount(), mapOf(1 to 3, 2 to 4, 3 to 124, 4 to 1, 5 to 1, 10 to 16, 20 to 6, 2147483647 to 8))
        assertEquals(types.map { it.category }.groupingBy { it }.eachCount(), mapOf(
            SpawnCategory.MONSTER to 46, SpawnCategory.CREATURE to 31, SpawnCategory.AMBIENT to 1, SpawnCategory.AXOLOTLS to 1,
            SpawnCategory.UNDERGROUND_WATER_CREATURE to 1, SpawnCategory.WATER_CREATURE to 3, SpawnCategory.WATER_AMBIENT to 4, SpawnCategory.MISC to 76,
        ))
        assertEquals(types.count { it.fireImmunity == FireImmunity.IMMUNE }, 15)
        assertEquals(types.count { it.fireImmunity == FireImmunity.BY_STATE }, 2)
        assertEquals(types.count { !it.peaceful }, 39)
        assertEquals(types.count { it.spawnEgg != null }, 89)
        assertEquals(types.filter { !it.summonable }.map { it.identifier.path }, listOf("player", "fishing_bobber"))
        assertEquals(types.sumOf { (it.trackingRange * (registries.entityType.getId(it) + 1)).toDouble() }, 117612.0)
        assertEquals(types.sumOf { ((if (it.updateInterval == Int.MAX_VALUE) 0 else it.updateInterval) * (registries.entityType.getId(it) + 1)).toDouble() }, 55653.0)
        assertEquals(types.sumOf { (registries.entityType.getId(it) + 1) * it.width.toString().toDouble() }, 11685.3155644, 1.0E-6)
        assertEquals(types.sumOf { (registries.entityType.getId(it) + 1) * it.height.toString().toDouble() }, 15559.9925, 1.0E-6)
    }

    fun `spawn eggs`() {
        assertEquals(type("zombie").spawnEgg?.identifier?.path, "zombie_spawn_egg")
        assertNull(type("giant").spawnEgg)
        assertNull(type("player").spawnEgg)
    }

    fun `attribute sets`() {
        val cow = type("cow").attributes
        assertEquals(cow.size, 28)
        assertEquals(cow[MinecraftAttributes.MAX_HEALTH], 10.0)
        assertEquals(cow[MinecraftAttributes.MOVEMENT_SPEED], 0.20000000298023224)
        assertFalse(cow.containsKey(MinecraftAttributes.ATTACK_DAMAGE))

        val nautilus = type("nautilus").attributes
        assertEquals(nautilus.size, 29)
        assertEquals(nautilus[MinecraftAttributes.ATTACK_DAMAGE]!!, 3.0, 0.0)
        assertEquals(nautilus[MinecraftAttributes.KNOCKBACK_RESISTANCE], 0.30000001192092896)

        assertEquals(type("allay").attributes.size, 29)
        assertEquals(type("camel_husk").attributes, type("camel").attributes)
        assertEquals(type("slime").attributes.size, 28)
        assertEquals(type("slime").attributes[MinecraftAttributes.ATTACK_DAMAGE], 2.0)
        assertEquals(type("phantom").attributes.size, 28)
        assertEquals(type("sulfur_cube").attributes.size, 28)
        assertEquals(type("sulfur_cube").attributes[MinecraftAttributes.TEMPT_RANGE], 8.0)
        assertEquals(type("wither_skeleton").attributes[MinecraftAttributes.ATTACK_DAMAGE], 2.0)
        assertEquals(type("zombie_nautilus").attributes[MinecraftAttributes.MOVEMENT_SPEED], 1.100000023841858)
        assertEquals(type("horse").attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.22499999403953552)
        assertEquals(type("zombie_horse").attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.22499999403953552)
        assertEquals(type("skeleton_horse").attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.20000000298023224)
        assertEquals(type("panda").attributes[MinecraftAttributes.MAX_HEALTH], 20.0)
        assertEquals(type("strider").attributes[MinecraftAttributes.MAX_HEALTH], 20.0)
        assertEquals(type("fox").attributes[MinecraftAttributes.FOLLOW_RANGE], 32.0)
        assertEquals(type("wandering_trader").attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.7)
        assertEquals(type("mannequin").attributes.size, 26)
        assertFalse(type("mannequin").attributes.containsKey(MinecraftAttributes.FOLLOW_RANGE))
        assertEquals(type("player").attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.10000000149011612)
        assertEquals(type("player").attributes.size, 36)
        assertEquals(type("zombie").attributes.size, 29)
    }


    fun `fire immunity list`() {
        val immune = types().filter { it.fireImmunity == FireImmunity.IMMUNE }.map { it.identifier.path }.toSet()
        assertEquals(immune, setOf(
            "area_effect_cloud", "blaze", "end_crystal", "ender_dragon", "ghast", "magma_cube", "shulker", "strider",
            "tnt", "vex", "warden", "wither", "wither_skeleton", "zoglin", "zombified_piglin",
        ))
        assertEquals(types().filter { it.fireImmunity == FireImmunity.VULNERABLE }.size, 146)
    }

    fun `peaceful allowed monsters`() {
        assertEquals(types().filter { !it.peaceful }.size, 39)
        assertEquals(types().filter { it.peaceful && it.category == SpawnCategory.MONSTER }.map { it.identifier.path }.toSet(),
            setOf("camel_husk", "ender_dragon", "piglin", "shulker", "sulfur_cube", "zombie_horse", "zombie_nautilus"))
        assertEquals(types().count { it.spawnEgg != null }, 89)
        assertEquals(types().count { it.spawnEgg == null }, 74)
    }

    fun `baby size table`() {
        val rows = listOf(
            Triple("axolotl", 0.375f to 0.21f, 0.09375f),
            Triple("cat", 0.3f to 0.35f, 0.34375f),
            Triple("chicken", 0.3f to 0.4f, 0.28125f),
            Triple("hoglin", 0.75f to 0.85f, 0.625f),
            Triple("panda", 0.65f to 0.625f, 0.28125f),
            Triple("pig", 0.45f to 0.45f, 0.40625f),
            Triple("polar_bear", 0.7f to 0.7f, 0.34375f),
            Triple("rabbit", 0.24f to 0.4f, 0.39f),
            Triple("sheep", 0.45f to 0.65f, 0.65625f),
            Triple("sniffer", 0.95f to 0.875f, 0.525f),
            Triple("strider", 0.45f to 0.85f, 0.4375f),
            Triple("villager", 0.49f to 0.98f, 0.63f),
            Triple("wandering_trader", 0.3f to 0.975f, 0.81f),
            Triple("wolf", 0.3f to 0.425f, 0.34375f),
            Triple("nautilus", 0.4375f to 0.475f, 0.13755f),
            Triple("squid", 0.5f to 0.5f, 0.37f),
            Triple("glow_squid", 0.5f to 0.5f, 0.37f),
        )
        for ((name, size, eye) in rows) {
            val entity = build(name, LivingEntity::class.java)
            entity.data[16] = true
            assertSize(entity, size.first, size.second, eye)
        }
        val mooshroom = build("mooshroom", LivingEntity::class.java)
        mooshroom.data[16] = true
        assertSize(mooshroom, 0.45f, 0.7f, 0.69f)

        val camel = build("camel", Camel::class.java)
        camel.data[16] = true
        assertSize(camel, 0.95f, 1.4f, 1.38f)
        camel.data[6] = Poses.SITTING
        assertSize(camel, 0.95f, 0.425f, 0.41f)

        val zombieVillager = build("zombie_villager", Zombie::class.java)
        zombieVillager.data[16] = true
        assertSize(zombieVillager, 0.49f, 0.98f, 0.67f)
        val piglin = build("piglin", LivingEntity::class.java)
        piglin.data[17] = true
        assertSize(piglin, 0.49f, 0.98f, 0.78f)
        val zombified = build("zombified_piglin", Zombie::class.java)
        zombified.data[16] = true
        assertSize(zombified, 0.49f, 0.98f, 0.78f)
        val zoglin = build("zoglin", LivingEntity::class.java)
        zoglin.data[16] = true
        assertSize(zoglin, 0.75f, 0.85f, 0.625f)
    }

    fun `type size aggregates`() {
        val types = types()
        assertEquals(types.groupingBy { it.width.toString() }.eachCount(), mapOf(
            "1.375" to 22, "0.6" to 29, "0.5" to 14, "0.25" to 13, "0.9" to 13, "0.98" to 9, "1.3964844" to 7, "0.0" to 6,
            "0.7" to 6, "0.3125" to 5, "0.4" to 5, "1.0" to 4, "0.49" to 3, "1.4" to 3, "1.7" to 2, "0.8" to 2,
            "0.52" to 2, "0.875" to 2, "4.0" to 2, "0.35" to 1, "6.0" to 1, "0.75" to 1, "0.55" to 1, "1.9975" to 1,
            "16.0" to 1, "2.0" to 1, "3.6" to 1, "0.85" to 1, "0.375" to 1, "1.3" to 1, "1.95" to 1, "1.9" to 1, "1.2" to 1,
        ))
        assertEquals(types.groupingBy { it.height.toString() }.eachCount(), mapOf(
            "0.5625" to 22, "1.95" to 15, "0.25" to 14, "0.5" to 13, "0.7" to 12, "0.0" to 6, "0.3125" to 5, "1.4" to 5,
            "0.9" to 4, "1.99" to 4, "0.3" to 4, "0.98" to 3, "1.0" to 3, "0.8" to 4, "1.6" to 4, "0.4" to 3, "0.6" to 3,
            "1.8" to 3, "2.375" to 2, "2.7" to 2, "1.7" to 2, "2.9" to 2, "4.0" to 2, "0.85" to 2, "1.87" to 2,
            "0.52" to 2, "0.95" to 2, "1.3" to 2, "0.65" to 1, "1.975" to 1, "0.42" to 1, "1.77" to 1, "1.5" to 1,
            "1.9975" to 1, "2.0" to 1, "8.0" to 1, "12.0" to 1, "1.25" to 1, "2.2" to 1, "0.49" to 1, "1.75" to 1,
            "1.9" to 1, "3.5" to 1, "2.4" to 1,
        ))
        assertEquals(types.groupingBy { it.eyeHeight.toString() }.eachCount(), mapOf(
            "0.5625" to 22, "0.2125" to 14, "0.0" to 10, "1.74" to 9, "0.595" to 8, "0.425" to 5, "0.13" to 5,
            "1.62" to 5, "1.6575" to 4, "1.52" to 4, "0.26" to 3, "0.2751" to 3, "0.4" to 3, "1.19" to 3,
            "1.79" to 3, "0.265625" to 3, "0.45" to 2, "0.3" to 2, "2.275" to 2, "1.3" to 2, "1.445" to 2,
            "0.85" to 2, "1.7" to 2, "2.6" to 2, "1.7765" to 2, "0.325" to 2, "0.175" to 2, "0.68" to 2,
            "0.36" to 1, "1.7775" to 1, "1.53" to 1, "1.3452" to 1, "0.35" to 1, "0.644" to 1, "0.195" to 1,
            "0.8125" to 1, "2.3" to 1, "1.425" to 1, "0.99875" to 1, "6.8" to 1, "2.55" to 1, "0.83300006" to 1,
            "10.44" to 1, "1.105" to 1, "2.295" to 1, "0.0625" to 1, "1.0625" to 1, "0.54" to 1, "0.765" to 1,
            "0.455" to 1, "0.59" to 1, "1.8700001" to 1, "1.235" to 1, "0.5" to 1, "1.05" to 1, "0.19500001" to 1,
            "0.15" to 1, "0.34" to 1, "0.65" to 1, "0.51875" to 1, "2.4650002" to 1, "2.9750001" to 1, "2.1" to 1,
        ))
    }

    fun `item frame box`() {
        val frame = build("item_frame", ItemFrame::class.java)
        frame.init()
        assertEquals(frame.defaultAABB!!.max.x - frame.defaultAABB!!.min.x, 0.75)
        assertEquals(frame.defaultAABB!!.max.y - frame.defaultAABB!!.min.y, 0.75)
        assertEquals(frame.defaultAABB!!.max.z - frame.defaultAABB!!.min.z, 0.0625)
        val mapId = ItemComponents(mapOf(minecraft("map_id") to 5))
        frame.data[9] = ItemStack(registries.item["minecraft:filled_map"]!!, components = mapId)
        assertEquals(frame.defaultAABB!!.max.x - frame.defaultAABB!!.min.x, 1.0)
        assertEquals(frame.physics.aabb!!.max.x - frame.physics.aabb!!.min.x, 1.0)
        frame.data[9] = ItemStackUtil.of(registries.item["minecraft:filled_map"]!!, 1)
        assertEquals(frame.defaultAABB!!.max.x - frame.defaultAABB!!.min.x, 0.75)
        frame.data[9] = ItemStack(registries.item["minecraft:paper"]!!, components = mapId)
        assertEquals(frame.defaultAABB!!.max.x - frame.defaultAABB!!.min.x, 1.0)
        frame.data[9] = null
        assertEquals(frame.defaultAABB!!.max.x - frame.defaultAABB!!.min.x, 0.75)
        assertEquals(frame.physics.aabb!!.max.x - frame.physics.aabb!!.min.x, 0.75)
    }

    fun `leash knot position and box`() {
        val knot = type("leash_knot").build(session, Vec3d(10.2, 64.9, -3.1), EntityRotation.EMPTY, EntityData(session), UUID.randomUUID())!!
        knot.init()
        assertEquals(knot.physics.position, Vec3d(10.5, 64.375, -3.5))
        assertEquals(knot.physics.aabb!!.min, Vec3d(10.3125, 64.375, -3.6875))
        assertEquals(knot.physics.aabb!!.max, Vec3d(10.6875, 64.875, -3.3125))
        knot.forceTeleport(Vec3d(-0.25, 3.0, 7.99))
        assertEquals(knot.physics.position, Vec3d(-0.5, 3.375, 7.5))
        assertSize(knot, 0.375f, 0.5f, 0.0625f)
    }

    fun `display collision box`() {
        for (name in listOf("block_display", "item_display", "text_display")) {
            val display = build(name)
            display.init()
            display.forceTeleport(Vec3d(1.5, 64.0, -2.25))
            assertSize(display, 0.0f, 0.0f, 0.0f)
            assertBox(display, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
            assertEquals(display.physics.aabb, AABB(Vec3d(1.5, 64.0, -2.25), Vec3d(1.5, 64.0, -2.25)))
        }
    }

    fun `armor stand scale refresh`() {
        val stand = build("armor_stand", ArmorStand::class.java)
        stand.init()
        scale(stand, 2.0)
        stand.forceTick()
        assertEquals(stand.dimensions.x, 1.0f)
        assertEquals(stand.dimensions.y, 3.95f)
        assertBox(stand, -0.5, 0.0, -0.5, 0.5, 3.950000047683716, 0.5)
        assertEquals(stand.physics.aabb!!.max.y - stand.physics.aabb!!.min.y, 3.950000047683716)
        stand.data[15] = 0x01.toByte()
        assertSize(stand, 0.5f, 1.975f, 1.975f)
    }

    fun `item frame position is its anchor block centre moved toward the wall`() {
        val frame = type("item_frame").build(session, Vec3d(709.0, 125.0, 214.0), EntityRotation.EMPTY, EntityData(session), UUID.randomUUID())!! as ItemFrame
        frame.init()
        frame.setObjectData(2)
        assertEquals(frame.physics.position, Vec3d(709.5, 125.5, 214.96875))
        frame.setObjectData(1)
        assertEquals(frame.physics.position, Vec3d(709.5, 125.03125, 214.5))
        frame.forceTeleport(Vec3d(-0.25, 3.9, 7.0))
        assertEquals(frame.physics.position, Vec3d(-0.5, 3.03125, 7.5))
        frame.setObjectData(2)
        frame.snap(Vec3d(709.0, 125.0, 214.0), 0.0f, 0.0f)
        assertEquals(frame.physics.position, Vec3d(709.5, 125.5, 214.96875))
    }

    fun `painting variant and direction updates use the original anchor block`() {
        val painting = build("painting", Painting::class.java)
        painting.init()
        painting.forceTeleport(Vec3d(0.0, -28.0, -4.0))
        painting.setObjectData(2)
        painting.onSpawn(0.0f)
        painting.data[9] = Motif(minecraft("wide"), 3, 2)
        painting.refreshDimensions()
        val physics = painting.physics
        assertEquals(physics.position, Vec3d(0.5, -27.0, -3.03125))
        assertEquals(physics.oldPosition, physics.position)
        assertEquals(physics.aabb!!.min, Vec3d(-1.0, -28.0, -3.0625))
        assertEquals(physics.aabb!!.max, Vec3d(2.0, -26.0, -3.0))

        painting.data[9] = Motif(minecraft("square"), 2, 2)
        assertEquals(physics.position, Vec3d(0.0, -27.0, -3.03125))
        painting.data[8] = Directions.WEST
        assertEquals(physics.position, Vec3d(0.96875, -27.0, -3.0))
        painting.snap(Vec3d(-0.25, 3.9, 7.0), 0.0f, 45.0f)
        assertEquals(physics.position, Vec3d(-0.03125, 4.0, 8.0))
        assertEquals(physics.rotation, EntityRotation(90.0f, 0.0f))
        painting.data[9] = Motif(minecraft("small"), 1, 1)
        assertEquals(physics.position, Vec3d(-0.03125, 3.5, 7.5))
        assertEquals(physics.oldPosition, physics.position)
    }

    fun `shulker peek 127`() {
        val shulker = build("shulker", Shulker::class.java)
        shulker.init()
        shulker.data[17] = 127.toByte()
        repeat(26) { shulker.forceTick() }
        assertSize(shulker, 1.0f, 2.27f, 1.135f)
    }

    fun `horse default attributes`() {
        val horse = type("horse").attributes
        assertEquals(horse[MinecraftAttributes.MAX_HEALTH], 53.0)
        assertEquals(horse[MinecraftAttributes.MOVEMENT_SPEED], 0.22499999403953552)
        assertEquals(horse[MinecraftAttributes.HORSE_JUMP_STRENGTH]!!, 0.7)
    }

    fun `jump strength default is the single precision literal`() {
        assertEquals(MinecraftAttributes.HORSE_JUMP_STRENGTH.fallback, 0.41999998688697815)
    }

    fun `derived eye heights are single precision products`() {
        for (name in listOf("chest_minecart", "command_block_minecart", "furnace_minecart", "hopper_minecart", "minecart", "ocelot", "spawner_minecart", "tnt_minecart", "hoglin", "polar_bear", "zoglin", "falling_block", "ravager", "wither", "blaze")) {
            val type = type(name)
            assertEquals(type.eyeHeight, type.height * 0.85f, name)
        }
    }


    fun `new entity metadata fields`() {
        val armadillo = build("armadillo", Armadillo::class.java)
        armadillo.data[18] = 1
        assertEquals(armadillo.state, Armadillo.States.ROLLING)

        val bogged = build("bogged", LivingEntity::class.java)
        bogged.data[16] = true
        assertTrue(org.libreblock.data.entities.entities.monster.Bogged::class.java.cast(bogged).isSheared)

        val golem = build("copper_golem", LivingEntity::class.java) as org.libreblock.data.entities.entities.animal.CopperGolem
        golem.data[16] = 3
        golem.data[17] = 2
        assertEquals(golem.oxidation, org.libreblock.data.entities.entities.animal.CopperGolem.Oxidation.OXIDIZED)
        assertEquals(golem.state, org.libreblock.data.entities.entities.animal.CopperGolem.States.GETTING_NO_ITEM)

        val creaking = build("creaking", LivingEntity::class.java) as org.libreblock.data.entities.entities.monster.Creaking
        creaking.data[16] = false
        creaking.data[17] = true
        creaking.data[18] = true
        assertFalse(creaking.canMove)
        assertTrue(creaking.isActive)
        assertTrue(creaking.isTearingDown)

        val ghast = build("happy_ghast", LivingEntity::class.java) as org.libreblock.data.entities.entities.animal.HappyGhast
        ghast.data[18] = true
        ghast.data[19] = true
        assertTrue(ghast.isLeashHolder)
        assertTrue(ghast.staysStill)

        val mannequin = build("mannequin", LivingEntity::class.java) as org.libreblock.data.entities.entities.Mannequin
        mannequin.data[18] = true
        assertTrue(mannequin.isImmovable)
        mannequin.data[17] = mapOf("profile_kind" to 0, "username" to "Player1")
        assertEquals(mannequin.profile?.get("username"), "Player1")

        val nautilus = build("nautilus", LivingEntity::class.java) as org.libreblock.data.entities.entities.animal.water.Nautilus
        nautilus.data[20] = true
        assertTrue(nautilus.isDashing)

        val zombieNautilus = build("zombie_nautilus", LivingEntity::class.java) as org.libreblock.data.entities.entities.animal.water.ZombieNautilus
        zombieNautilus.data[21] = 3
        assertEquals(zombieNautilus.variant, 3)

        val sulfur = build("sulfur_cube", LivingEntity::class.java) as org.libreblock.data.entities.entities.monster.SulfurCube
        sulfur.data[19] = 40
        sulfur.data[20] = true
        assertEquals(sulfur.maxFuse, 40)
        assertTrue(sulfur.isFromBucket)

        val cushion = build("cushion", Entity::class.java) as org.libreblock.data.entities.entities.Cushion
        cushion.data[8] = 14
        assertEquals(cushion.color, org.libreblock.data.colors.DyeColors.RED.rgb)

        val camelHusk = build("camel_husk", Camel::class.java)
        assertFalse(camelHusk.dashing)
    }

    fun `more sizes`() {
        assertEquals(type("blaze").eyeHeight, 1.53f)

        val puffer = build("pufferfish", LivingEntity::class.java)
        puffer.data[17] = 5
        assertSize(puffer, 0.7f, 0.7f, 0.455f)
        puffer.data[17] = -3
        assertSize(puffer, 0.7f, 0.7f, 0.455f)

        assertEquals(type("zombie").peaceful, false)
        assertTrue(type("piglin").peaceful)
        assertTrue(type("ender_dragon").peaceful)

        assertEquals(type("frostbite").factory.identifier.path, "frostbite")
        assertEquals(type("parched").factory.identifier.path, "parched")
    }

    fun `adult and baby sizes`() {
        val zombie = build("zombie", Zombie::class.java)
        assertSize(zombie, 0.6f, 1.95f, 1.74f)
        scale(zombie, 2.0)
        assertSize(zombie, 1.2f, 3.9f, 3.48f)
        scale(zombie, 1.0)
        zombie.data[16] = true
        assertSize(zombie, 0.49f, 0.98f, 0.775f)

        val husk = build("husk", Zombie::class.java)
        husk.data[16] = true
        assertSize(husk, 0.49f, 0.98f, 0.825f)

        val bee = build("bee", LivingEntity::class.java)
        bee.data[16] = true
        assertSize(bee, 0.275f, 0.25f, 0.15f)

        val horse = build("horse", LivingEntity::class.java)
        horse.data[16] = true
        assertSize(horse, 0.97753906f, 1.12f, 1.064f)
        val skeletonHorse = build("skeleton_horse", LivingEntity::class.java)
        skeletonHorse.data[16] = true
        assertSize(skeletonHorse, 0.97753906f, 1.12f, 1.064f)
        val zombieHorse = build("zombie_horse", LivingEntity::class.java)
        zombieHorse.data[16] = true
        assertSize(zombieHorse, 0.97753906f, 1.12f, 1.064f)

        val cow = build("cow", Cow::class.java)
        cow.data[16] = true
        assertSize(cow, 0.45f, 0.7f, 0.69f)

        val donkey = build("donkey", LivingEntity::class.java)
        donkey.data[16] = true
        assertSize(donkey, 0.6982422f, 0.75f, 0.7125f)

        val llama = build("llama", LivingEntity::class.java)
        llama.data[16] = true
        assertSize(llama, 0.45f, 0.935f, 0.88825f)

        val turtle = build("turtle", LivingEntity::class.java)
        turtle.data[16] = true
        assertSize(turtle, 0.36f, 0.120000005f, 0.102000006f)

        val dolphin = build("dolphin", LivingEntity::class.java)
        dolphin.data[16] = true
        assertSize(dolphin, 0.585f, 0.39000002f, 0.09375f)

        val fox = build("fox", LivingEntity::class.java)
        fox.data[16] = true
        assertSize(fox, 0.36f, 0.42000002f, 0.34375f)

        val armadillo = build("armadillo", Armadillo::class.java)
        armadillo.data[16] = true
        assertSize(armadillo, 0.42000002f, 0.39000002f, 0.21875f)
    }

    fun `player and mannequin poses`() {
        val villager = build("villager", LivingEntity::class.java)
        villager.data[6] = Poses.SLEEPING
        scale(villager, 2.0)
        assertSize(villager, 0.2f, 0.2f, 0.2f)

        val mannequin = build("mannequin", LivingEntity::class.java)
        mannequin.data[6] = Poses.SNEAKING
        assertSize(mannequin, 0.6f, 1.5f, 1.27f)
        mannequin.data[6] = Poses.SWIMMING
        assertSize(mannequin, 0.6f, 0.6f, 0.4f)
        mannequin.data[6] = Poses.DYING
        scale(mannequin, 2.0)
        assertSize(mannequin, 0.2f, 0.2f, 1.62f)
        mannequin.data[6] = Poses.LONG_JUMPING
        assertSize(mannequin, 1.2f, 3.6f, 3.24f)
    }

    fun `sleeping beats every type size`() {
        val slime = build("slime", Slime::class.java)
        slime.data[18] = 4
        val phantom = build("phantom", Phantom::class.java)
        phantom.data[16] = 64
        val puffer = build("pufferfish", LivingEntity::class.java)
        puffer.data[17] = 2
        val sniffer = build("sniffer", Sniffer::class.java)
        sniffer.data[18] = Sniffer.States.DIGGING
        val stand = build("armor_stand", ArmorStand::class.java)
        stand.init()
        for (entity in listOf(slime, build("magma_cube"), phantom, puffer, build("salmon"), build("shulker"), stand, sniffer)) {
            entity.data[6] = Poses.SLEEPING
            assertSize(entity, 0.2f, 0.2f, 0.2f)
        }
    }

    fun `never babies`() {
        for (name in listOf("camel_husk", "frog", "parrot", "zombie_nautilus")) {
            val mob = build(name, AgeableMob::class.java)
            mob.data[AgeableMob.BABY] = true
            assertFalse(mob.isBaby, name)
            assertSize(mob, type(name).width, type(name).height, type(name).eyeHeight)
        }
    }

    fun `special sizes`() {
        val camel = build("camel", Camel::class.java)
        camel.data[6] = Poses.SITTING
        assertSize(camel, 1.7f, 0.94500005f, 0.845f)

        val camelHusk = build("camel_husk", Camel::class.java)
        camelHusk.data[6] = Poses.SITTING
        assertSize(camelHusk, 1.7f, 0.94500005f, 0.845f)

        val goat = build("goat", Goat::class.java)
        goat.data[6] = Poses.LONG_JUMPING
        assertSize(goat, 0.63f, 0.90999997f, 0.7735f)
        goat.data[16] = true
        assertSize(goat, 0.315f, 0.45499998f, 0.415625f)

        val warden = build("warden", Warden::class.java)
        warden.data[6] = Poses.DIGGING
        scale(warden, 2.0)
        assertSize(warden, 0.9f, 1.0f, 0.85f)

        val sniffer = build("sniffer", Sniffer::class.java)
        sniffer.data[16] = true
        sniffer.data[18] = Sniffer.States.DIGGING
        assertSize(sniffer, 0.95f, 0.675f, 0.405f)

        val stand = build("armor_stand", ArmorStand::class.java)
        stand.init()
        stand.data[15] = 0x11.toByte()
        assertSize(stand, 0.0f, 0.0f, 0.0f)
        stand.data[15] = 0x01.toByte()
        assertSize(stand, 0.25f, 0.9875f, 0.9875f)

        val cloud = build("area_effect_cloud", Entity::class.java)
        cloud.init()
        cloud.data[8] = 40.0f
        assertSize(cloud, 80.0f, 0.5f, 0.425f)

        val interaction = build("interaction", Entity::class.java)
        interaction.init()
        assertSize(interaction, 0.0f, 0.0f, 0.0f)
        assertBox(interaction, -0.5, 0.0, -0.5, 0.5, 1.0, 0.5)
        assertEquals(interaction.physics.aabb!!.max.y - interaction.physics.aabb!!.min.y, 1.0)
        interaction.data[8] = 1.0f
        assertSize(interaction, 1.0f, 1.0f, 0.85f)
        interaction.data[8] = 2.0f
        interaction.data[9] = 3.0f
        assertSize(interaction, 2.0f, 3.0f, 2.5500002f)
        interaction.data[8] = 0.0f
        assertSize(interaction, 0.0f, 3.0f, 2.5500002f)
        assertBox(interaction, 0.0, 0.0, 0.0, 0.0, 3.0, 0.0)

        val dragon = build("ender_dragon", LivingEntity::class.java)
        scale(dragon, 2.0)
        assertSize(dragon, 16.0f, 8.0f, 6.8f)

        val ghast = build("happy_ghast", LivingEntity::class.java)
        ghast.data[16] = true
        scale(ghast, 2.0)
        assertSize(ghast, 0.95f, 0.95f, 0.46875f)
        ghast.data[16] = false
        scale(ghast, 0.5)
        assertSize(ghast, 2.0f, 2.0f, 1.3f)

        val slime = build("slime", Slime::class.java)
        slime.data[18] = 4
        assertSize(slime, 2.08f, 2.08f, 1.3f)

        val phantom = build("phantom", Phantom::class.java)
        phantom.data[16] = 64
        assertSize(phantom, 9.54f, 5.3f, 1.855f)

        val puffer = build("pufferfish", LivingEntity::class.java)
        assertSize(puffer, 0.35f, 0.35f, 0.2275f)
        puffer.data[17] = 1
        assertSize(puffer, 0.48999998f, 0.48999998f, 0.3185f)
        puffer.data[17] = 2
        assertSize(puffer, 0.7f, 0.7f, 0.455f)

        val salmon = build("salmon", LivingEntity::class.java)
        salmon.data[17] = -1
        assertSize(salmon, 0.35f, 0.2f, 0.13f)
        salmon.data[17] = 7
        assertSize(salmon, 1.05f, 0.6f, 0.39f)
        salmon.data[17] = 0
        assertSize(salmon, 0.35f, 0.2f, 0.13f)
        salmon.data[17] = 2
        assertSize(salmon, 1.05f, 0.6f, 0.39f)
        salmon.data[17] = 1
        assertSize(salmon, 0.7f, 0.4f, 0.26f)
    }

    fun `shulker sizes and boxes`() {
        val shulker = build("shulker", Shulker::class.java)
        scale(shulker, 5.0)
        assertSize(shulker, 3.0f, 3.0f, 1.5f)

        val floor = shulker(Directions.DOWN, 0, 0)
        assertSize(floor, 1.0f, 1.0f, 0.5f)
        assertBox(floor, -0.5, 0.0, -0.5, 0.5, 1.0, 0.5)

        val half = shulker(Directions.DOWN, 50, 11)
        assertSize(half, 1.0f, 1.5f, 0.75f)
        assertBox(half, -0.5, 0.0, -0.5, 0.5, 1.5, 0.5)

        val full = shulker(Directions.DOWN, 100, 20)
        assertSize(full, 1.0f, 2.0f, 1.0f)
        assertBox(full, -0.5, 0.0, -0.5, 0.5, 2.0, 0.5)

        val negative = shulker(Directions.DOWN, (-50).toByte(), 10)
        assertSize(negative, 1.0f, 1.0f, 0.5f)
        assertBox(negative, -0.5, 0.0, -0.5, 0.5, 1.5, 0.5)

        val ceiling = shulker(Directions.UP, 100, 20)
        assertSize(ceiling, 1.0f, 1.0f, 0.5f)
        assertBox(ceiling, -0.5, -1.0, -0.5, 0.5, 1.0, 0.5)

        val north = shulker(Directions.NORTH, 100, 20)
        assertSize(north, 1.0f, 1.0f, 0.5f)
        assertBox(north, -0.5, 0.0, -0.5, 0.5, 1.0, 1.5)

        val south = shulker(Directions.SOUTH, 100, 20)
        assertSize(south, 1.0f, 1.0f, 0.5f)
        assertBox(south, -0.5, 0.0, -1.5, 0.5, 1.0, 0.5)

        val west = shulker(Directions.WEST, 100, 20)
        assertSize(west, 1.0f, 1.0f, 0.5f)
        assertBox(west, -0.5, 0.0, -0.5, 1.5, 1.0, 0.5)

        val east = shulker(Directions.EAST, 100, 20)
        assertSize(east, 1.0f, 1.0f, 0.5f)
        assertBox(east, -1.5, 0.0, -0.5, 0.5, 1.0, 0.5)
    }

    fun `shulker reported size lags attachment change`() {
        val shulker = shulker(Directions.DOWN, 50, 11)
        assertSize(shulker, 1.0f, 1.5f, 0.75f)

        shulker.data[16] = Directions.NORTH
        assertSize(shulker, 1.0f, 1.5f, 0.75f)
        assertBox(shulker, -0.5, 0.0, -0.5, 0.5, 1.0, 1.0)

        shulker.data[17] = 0
        shulker.forceTick()
        assertSize(shulker, 1.0f, 1.0f, 0.5f)
        assertBox(shulker, -0.5, 0.0, -0.5, 0.5, 1.0, 0.9218017160892487)

        shulker.data[16] = Directions.DOWN
        assertSize(shulker, 1.0f, 1.0f, 0.5f)
        assertBox(shulker, -0.5, 0.0, -0.5, 0.5, 1.4218017160892487, 0.5)

        shulker.data[17] = 100
        shulker.forceTick()
        assertSize(shulker, 1.0f, 1.5f, 0.75f)
        assertBox(shulker, -0.5, 0.0, -0.5, 0.5, 1.5, 0.5)
    }

    fun `client cube and phantom sizes are unclamped`() {
        val slime = build("slime", Slime::class.java)
        slime.data[18] = 0
        assertSize(slime, 0.0f, 0.0f, 0.0f)
        slime.data[18] = 200
        assertSize(slime, 104.0f, 104.0f, 65.0f)

        val phantom = build("phantom", Phantom::class.java)
        phantom.data[16] = 100
        assertSize(phantom, 14.4f, 8.0f, 2.8f)
    }

    fun `scaled eye height is the record eye times the scale`() {
        assertEquals(build("cod", LivingEntity::class.java).eyeHeight, 0.195f)
        val axolotl = build("axolotl", LivingEntity::class.java)
        scale(axolotl, 1.5)
        assertEquals(axolotl.eyeHeight, 0.41264999f)
    }

    private fun base(entity: LivingEntity, attribute: AttributeType) = entity.attributes.getOrCreate(attribute).base

    fun `cube mob attributes follow the size`() {
        val slime = build("slime", Slime::class.java)
        slime.data[18] = 4
        assertEquals(base(slime, MinecraftAttributes.MAX_HEALTH), 16.0)
        assertEquals(base(slime, MinecraftAttributes.MOVEMENT_SPEED), 0.6000000238418579)
        assertEquals(base(slime, MinecraftAttributes.ATTACK_DAMAGE), 4.0)

        val magma = build("magma_cube", LivingEntity::class.java)
        magma.data[18] = 1
        assertEquals(base(magma, MinecraftAttributes.MAX_HEALTH), 1.0)
        assertEquals(base(magma, MinecraftAttributes.MOVEMENT_SPEED), 0.30000001192092896)
        assertEquals(base(magma, MinecraftAttributes.ATTACK_DAMAGE), 1.0)
        assertEquals(base(magma, MinecraftAttributes.ARMOR), 3.0)
        magma.data[18] = Int.MIN_VALUE
        assertEquals(base(magma, MinecraftAttributes.ARMOR), -2147483648.0)
        assertEquals(magma.attributes[MinecraftAttributes.ARMOR], 0.0)

        val sulfur = build("sulfur_cube", LivingEntity::class.java)
        sulfur.data[18] = 2
        assertEquals(base(sulfur, MinecraftAttributes.MAX_HEALTH), 8.0)
        assertEquals(base(sulfur, MinecraftAttributes.MOVEMENT_SPEED), 0.4000000059604645)
        assertFalse(MinecraftAttributes.ATTACK_DAMAGE in sulfur.attributes)
    }

    fun `phantom attack damage follows size changes only`() {
        val phantom = build("phantom", Phantom::class.java)
        phantom.data[16] = 0
        assertEquals(base(phantom, MinecraftAttributes.ATTACK_DAMAGE), 2.0)
        phantom.data[16] = 3
        assertEquals(base(phantom, MinecraftAttributes.ATTACK_DAMAGE), 9.0)
        phantom.data[16] = 0
        assertEquals(base(phantom, MinecraftAttributes.ATTACK_DAMAGE), 6.0)
    }

    fun `state attribute replacements`() {
        val wolf = build("wolf", LivingEntity::class.java)
        wolf.data[18] = 0x04.toByte()
        assertEquals(base(wolf, MinecraftAttributes.MAX_HEALTH), 40.0)
        wolf.data[18] = 0x00.toByte()
        assertEquals(base(wolf, MinecraftAttributes.MAX_HEALTH), 8.0)

        val goat = build("goat", LivingEntity::class.java)
        goat.data[16] = true
        assertEquals(base(goat, MinecraftAttributes.ATTACK_DAMAGE), 1.0)
        goat.data[16] = false
        assertEquals(base(goat, MinecraftAttributes.ATTACK_DAMAGE), 2.0)

        val hoglin = build("hoglin", LivingEntity::class.java)
        hoglin.data[16] = true
        assertEquals(base(hoglin, MinecraftAttributes.ATTACK_DAMAGE), 0.5)
        hoglin.data[16] = false
        assertEquals(base(hoglin, MinecraftAttributes.ATTACK_DAMAGE), 6.0)

        val panda = build("panda", LivingEntity::class.java)
        panda.data[21] = 5.toByte()
        assertEquals(base(panda, MinecraftAttributes.MAX_HEALTH), 20.0)
        panda.data[22] = 5.toByte()
        assertEquals(base(panda, MinecraftAttributes.MAX_HEALTH), 10.0)
        val lazy = build("panda", LivingEntity::class.java)
        lazy.data[21] = 1.toByte()
        assertEquals(base(lazy, MinecraftAttributes.MOVEMENT_SPEED), 0.07000000029802322)

        val rabbit = build("rabbit", LivingEntity::class.java)
        rabbit.data[18] = 99
        assertEquals(base(rabbit, MinecraftAttributes.ARMOR), 8.0)
    }

    fun `polar bear standing`() {
        val bear = build("polar_bear", LivingEntity::class.java)
        bear.init()
        bear.data[18] = true
        assertEquals(bear.dimensions.y, 1.4f)
        assertEquals(bear.eyeHeight, 1.19f)
        bear.forceTick()
        assertEquals(bear.dimensions.y, 1.4f)
        bear.forceTick()
        assertEquals(bear.dimensions.y, 1.4f * (1.0f + 1.0f / 6.0f))
        repeat(4) { bear.forceTick() }
        assertEquals(bear.dimensions.y, 1.4f * (1.0f + 5.0f / 6.0f))
        bear.forceTick()
        assertEquals(bear.dimensions.y, 2.8f)
        assertEquals(bear.dimensions.x, 1.4f)
    }

    fun `table sine`() {
        assertEquals(SineTable.sin(0.0), 0.0f)
        assertEquals(SineTable.sin(Math.PI / 2), 1.0f)
        assertEquals(SineTable.sin(Math.PI), 0.0f)
        assertEquals(SineTable.sin(3 * Math.PI / 2), -1.0f)
        assertEquals(SineTable.sin(2 * Math.PI), 0.0f)
        assertEquals(SineTable.sin(-Math.PI / 2), -1.0f)
    }

    fun `wind charge box`() {
        val charge = build("wind_charge", Entity::class.java)
        assertEquals(charge.defaultAABB!!.min.y + 10.0, 9.849999994039536)
        assertEquals(charge.defaultAABB!!.max.y + 10.0, 10.162499994039536)
    }
}
