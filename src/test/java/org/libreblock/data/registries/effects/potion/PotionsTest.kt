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

package org.libreblock.data.registries.effects.potion

import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.registries.effects.potion.Potions.Effect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Table and test vectors of spec `data/potion-effects`: the table, expansion and contents colour. */
class PotionsTest {
    /** Data and identifiers: potion, base name, effects (effect amplifier duration) and opaque colour. */
    private val table = """
        water|=||default
        mundane|=||default
        thick|=||default
        awkward|=||default
        night_vision|=|night_vision 0 3600|FFC2FF66
        long_night_vision|night_vision|night_vision 0 9600|FFC2FF66
        invisibility|=|invisibility 0 3600|FFF6F6F6
        long_invisibility|invisibility|invisibility 0 9600|FFF6F6F6
        leaping|=|jump_boost 0 3600|FFFDFF84
        long_leaping|leaping|jump_boost 0 9600|FFFDFF84
        strong_leaping|leaping|jump_boost 1 1800|FFFDFF84
        fire_resistance|=|fire_resistance 0 3600|FFFF9900
        long_fire_resistance|fire_resistance|fire_resistance 0 9600|FFFF9900
        swiftness|=|speed 0 3600|FF33EBFF
        long_swiftness|swiftness|speed 0 9600|FF33EBFF
        strong_swiftness|swiftness|speed 1 1800|FF33EBFF
        slowness|=|slowness 0 1800|FF8BAFE0
        long_slowness|slowness|slowness 0 4800|FF8BAFE0
        strong_slowness|slowness|slowness 3 400|FF8BAFE0
        turtle_master|=|slowness 3 400;resistance 2 400|FF8D82E6
        long_turtle_master|turtle_master|slowness 3 800;resistance 2 800|FF8D82E6
        strong_turtle_master|turtle_master|slowness 5 400;resistance 3 400|FF8D85E6
        water_breathing|=|water_breathing 0 3600|FF98DAC0
        long_water_breathing|water_breathing|water_breathing 0 9600|FF98DAC0
        healing|=|instant_health 0 1|FFF82423
        strong_healing|healing|instant_health 1 1|FFF82423
        harming|=|instant_damage 0 1|FFA9656A
        strong_harming|harming|instant_damage 1 1|FFA9656A
        poison|=|poison 0 900|FF87A363
        long_poison|poison|poison 0 1800|FF87A363
        strong_poison|poison|poison 1 432|FF87A363
        regeneration|=|regeneration 0 900|FFCD5CAB
        long_regeneration|regeneration|regeneration 0 1800|FFCD5CAB
        strong_regeneration|regeneration|regeneration 1 450|FFCD5CAB
        strength|=|strength 0 3600|FFFFC700
        long_strength|strength|strength 0 9600|FFFFC700
        strong_strength|strength|strength 1 1800|FFFFC700
        weakness|=|weakness 0 1800|FF484D48
        long_weakness|weakness|weakness 0 4800|FF484D48
        luck|=|luck 0 6000|FF59C106
        slow_falling|=|slow_falling 0 1800|FFF3CFB9
        long_slow_falling|slow_falling|slow_falling 0 4800|FFF3CFB9
        wind_charged|=|wind_charged 0 3600|FFBDC9FF
        weaving|=|weaving 0 3600|FF78695A
        oozing|=|oozing 0 3600|FF99FFA3
        infested|=|infested 0 3600|FF8C9B8C
        freezing|=|freezing 0 900|FF9EEEEE
        long_freezing|freezing|freezing 0 1800|FF9EEEEE
    """.trimIndent().lines().map { it.split('|') }

    private fun effects(row: String) = row.split(';').filter { it.isNotEmpty() }.map { it.split(' ').let { (effect, amplifier, duration) -> Effect(minecraft(effect), amplifier.toInt(), duration.toInt()) } }

    private fun contents(potion: String?, vararg custom: Map<String, Any?>, color: Int? = null) = mapOf("potion" to potion, "custom_color" to color, "custom_effects" to custom.toList())

    private fun custom(effect: String, amplifier: Int = 0, duration: Int = 200, particles: Boolean = true) = mapOf(
        "id" to "minecraft:$effect",
        "details" to mapOf("amplifier" to amplifier, "duration" to duration, "ambient" to false, "show_particles" to particles, "show_icon" to true),
    )

    @Test
    fun `the table`() {
        assertEquals(48, Potions.ENTRIES.size)
        assertEquals(table.map { minecraft(it[0]) }, Potions.ENTRIES.map { it.identifier })
        for ((name, base, effects) in table) {
            val potion = Potions[minecraft(name)]!!
            assertEquals(if (base == "=") name else base, potion.baseName, name)
            assertEquals(effects(effects), potion.effects, name)
            assertTrue(potion.effects.size <= 2, name)
            assertTrue(potion.effects.all { !it.ambient && it.showParticles && it.showIcon }, name)
        }
        assertEquals(25, Potions.ENTRIES.map { it.baseName }.toSet().size)
        assertEquals(23, Potions.ENTRIES.count { it.baseName != it.identifier.path })
        assertEquals("freezing", Potions[minecraft("long_freezing")]!!.baseName)
        assertEquals("turtle_master", Potions[minecraft("turtle_master")]!!.baseName)
    }

    @Test
    fun `registry order`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        assertEquals(BuiltinRegistries["potion"].entries, Potions.ENTRIES.map { it.identifier })
        assertEquals(minecraft("strong_swiftness"), Potions.of(15)!!.identifier)
        assertEquals(minecraft("long_freezing"), Potions.of(47)!!.identifier)
        assertNull(Potions.of(48))
        assertNull(Potions.of(null))
        assertNull(Potions.of("minecraft:unknown"))
    }

    @Test
    fun `expanding a potion contents value`() {
        assertEquals(listOf(Effect(minecraft("speed"), 1, 1800, ambient = false, showParticles = true, showIcon = true)), Potions.effects(contents("minecraft:strong_swiftness")))
        assertEquals(listOf(Effect(minecraft("slowness"), 5, 400), Effect(minecraft("resistance"), 3, 400)), Potions.effects(contents("minecraft:strong_turtle_master")))
        assertEquals(emptyList(), Potions.effects(contents("minecraft:water")))
        assertEquals(Potions.effects(contents("minecraft:strong_swiftness")), Potions.effects(mapOf("potion_id" to 15)))

        val appended = Potions.effects(contents("minecraft:swiftness", custom("speed", 0, 3600), custom("poison", 2, 40, particles = false)))
        assertEquals(listOf(Effect(minecraft("speed"), 0, 3600), Effect(minecraft("speed"), 0, 3600), Effect(minecraft("poison"), 2, 40, showParticles = false)), appended)
        assertEquals(listOf(Effect(minecraft("luck"), 1, 200)), Potions.effects(contents(null, custom("luck", 1))))
    }

    @Test
    fun `has effects`() {
        assertFalse(Potions.hasEffects(contents(null)))
        for (potion in listOf("water", "mundane", "thick", "awkward")) {
            assertFalse(Potions.hasEffects(contents("minecraft:$potion")), potion)
            assertTrue(Potions.hasEffects(contents("minecraft:$potion", custom("luck"))), potion)
        }
        assertTrue(Potions.hasEffects(contents(null, custom("luck"))))
        assertEquals(44, Potions.ENTRIES.count { Potions.hasEffects(mapOf("potion" to it.identifier)) })
    }

    @Test
    fun `contents colour of the table`() {
        for ((name, _, _, color) in table) {
            assertEquals(if (color == "default") null else color.toLong(16).toInt(), Potions.color(contents("minecraft:$name")), name)
        }
        assertEquals(listOf("turtle_master", "long_turtle_master", "strong_turtle_master"), Potions.ENTRIES.filter { it.effects.size > 1 }.map { it.identifier.path })
    }

    @Test
    fun `contents colour`() {
        assertEquals(-3997850, Potions.color(contents("minecraft:night_vision")))
        assertEquals(listOf(0xA9656A to 2), Potions.weights(Potions.effects(contents("minecraft:strong_harming"))))
        assertEquals(0xFFA9656A.toInt(), Potions.color(contents("minecraft:strong_harming")))
        assertEquals(listOf(0x8BAFE0 to 4, 0x9146F0 to 3), Potions.weights(Potions.effects(contents("minecraft:turtle_master"))))
        assertEquals(0xFF8D82E6.toInt(), Potions.color(contents("minecraft:turtle_master")))
        assertEquals(listOf(0x8BAFE0 to 6, 0x9146F0 to 4), Potions.weights(Potions.effects(contents("minecraft:strong_turtle_master"))))
        assertEquals(0xFF8D85E6.toInt(), Potions.color(contents("minecraft:strong_turtle_master")))

        assertNull(Potions.color(contents("minecraft:awkward")))
        assertNull(Potions.color(contents(null)))
        assertEquals(0xFF33EBFF.toInt(), Potions.color(contents("minecraft:awkward", custom("speed"))))
        assertEquals(0xFF33EBFF.toInt(), Potions.color(contents("minecraft:swiftness", custom("poison", particles = false))))
        assertNull(Potions.color(contents("minecraft:water", custom("poison", particles = false))))
        assertEquals(0xFF123456.toInt(), Potions.color(contents("minecraft:poison", color = 0x00123456)))
        assertEquals(0xFF123456.toInt(), Potions.color(contents("minecraft:water", color = 0x00123456)))
    }

    @Test
    fun `colour mix`() {
        assertEquals(0xFF5500AA.toInt(), Potions.mix(listOf(0xFF0000 to 1, 0x0000FF to 2)))
        assertNull(Potions.mix(emptyList()))
    }
}
