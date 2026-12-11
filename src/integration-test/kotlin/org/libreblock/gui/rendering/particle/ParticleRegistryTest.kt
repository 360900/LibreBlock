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

package org.libreblock.gui.rendering.particle

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.DustParticleData
import org.libreblock.data.registries.particle.data.ParticleDataFactories
import org.libreblock.data.registries.registries.VanillaRegistries
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Data and identifiers of spec `rendering/particles`: the 26.4 registry, its payloads and the 26.3 page mapping. */
@Test(groups = ["particle"])
class ParticleRegistryTest {
    private val registries by lazy { VanillaRegistries.load(Versions["26.4"]!!, SimpleLatch(0)) }

    fun `registry ids 0 to 127`() {
        val names = listOf("angry_villager", "block", "block_marker", "bubble", "sulfur_bubbles", "noxious_gas", "noxious_gas_cloud", "geyser", "geyser_base", "geyser_poof", "geyser_plume", "cloud", "copper_fire_flame", "crit", "damage_indicator", "dragon_breath", "dripping_lava", "falling_lava", "landing_lava", "dripping_water", "falling_water", "dust", "dust_color_transition", "effect", "elder_guardian", "enchanted_hit", "enchant", "end_rod", "entity_effect", "explosion_emitter", "explosion", "freezing", "gust", "small_gust", "gust_emitter_large", "gust_emitter_small", "sonic_boom", "falling_dust", "firework", "fishing", "flame", "infested", "cherry_leaves", "pale_oak_leaves", "red_poplar_leaves", "orange_poplar_leaves", "yellow_poplar_leaves", "tinted_leaves", "sculk_soul", "sculk_charge", "sculk_charge_pop", "soul_fire_flame", "soul", "flash", "happy_villager", "composter", "heart", "instant_effect", "item", "vibration", "trail", "pause_mob_growth", "reset_mob_growth", "item_slime", "item_cobweb", "large_smoke", "lava", "mycelium", "note", "poof", "portal", "rain", "smoke", "white_smoke", "sneeze", "spit", "squid_ink", "sweep_attack", "totem_of_undying", "underwater", "splash", "witch", "bubble_pop", "current_down", "bubble_column_up", "nautilus", "dolphin", "campfire_cosy_smoke", "campfire_signal_smoke", "dripping_honey", "falling_honey", "landing_honey", "falling_nectar", "falling_spore_blossom", "ash", "crimson_spore", "warped_spore", "spore_blossom_air", "dripping_obsidian_tear", "falling_obsidian_tear", "landing_obsidian_tear", "reverse_portal", "white_ash", "small_flame", "snowflake", "dripping_dripstone_lava", "falling_dripstone_lava", "dripping_dripstone_water", "falling_dripstone_water", "glow_squid_ink", "glow", "wax_on", "wax_off", "electric_spark", "scrape", "shriek", "egg_crack", "dust_plume", "trial_spawner_detection", "trial_spawner_detection_ominous", "vault_connection", "dust_pillar", "ominous_spawning", "raid_omen", "trial_omen", "block_crumble", "firefly", "sulfur_cube_goo")
        assertEquals(names.size, 128)
        for ((id, name) in names.withIndex()) {
            val idLoc = minecraft(name)
            assertEquals(registries.particleType.getOrNull(id)?.identifier, idLoc, "id $id")
            assertTrue(idLoc in ParticleProviders, "missing provider for $idLoc")
        }
        assertNull(registries.particleType.getOrNull(128))
    }

    fun `page id mapping`() {
        assertEquals(registries.particleType.getId(registries.particleType[minecraft("large_smoke")]!!), 65)
        assertEquals(registries.particleType.getId(registries.particleType[minecraft("tinted_leaves")]!!), 47)
        assertNull(registries.particleType[minecraft("item_snowball")])
        assertEquals(registries.particleType.getOrNull(61)?.identifier, minecraft("pause_mob_growth"))
    }

    fun `limiter overriding types`() {
        val overriding = registries.particleType.filter { it.overrideLimiter }.map { it.identifier }.toSet()
        assertEquals(overriding, ParticleType.LIMITER_OVERRIDING)
        assertTrue(ParticleType(minecraft("explosion")).overrideLimiter)
        assertFalse(ParticleType(minecraft("smoke")).overrideLimiter)
    }

    fun `current down option`() {
        val session = ParticleTestUtil.session()
        val type = ParticleType(minecraft("current_down"))
        val data = ParticleDataFactories.read(PlayPacketTestUtil.buffer(session, "3F 00 00 00"), type) as CodecParticleData
        assertEquals(data.values["radius"], 0.5f)
    }

    fun `block option outside the state registry`() {
        val session = ParticleTestUtil.session()
        val type = ParticleType(minecraft("block"))
        val registry = session.registries.blockState
        val count = (0 until 200000).last { registry.contains(it) } + 1
        assertThrows { BlockParticleData.read(PlayInByteBuffer(varInt(count), session), type) }
        assertThrows { BlockParticleData.read(PlayInByteBuffer(varInt(-1), session), type) }
        assertEquals(BlockParticleData.read(PlayInByteBuffer(varInt(count - 1), session), type).blockState, registry.getOrNull(count - 1))
    }

    private fun varInt(value: Int): ByteArray {
        val bytes = mutableListOf<Byte>()
        var rest = value
        while (true) {
            if (rest and 0x7F.inv() == 0) {
                bytes += rest.toByte()
                return bytes.toByteArray()
            }
            bytes += ((rest and 0x7F) or 0x80).toByte()
            rest = rest ushr 7
        }
    }

    fun `block option air decodes`() {
        val session = ParticleTestUtil.session()
        val data = BlockParticleData.read(PlayPacketTestUtil.buffer(session, "00"), ParticleType(minecraft("block")))
        assertNull(data.blockState)
    }

    fun `dust scale is clamped`() {
        val type = ParticleType(minecraft("dust"))
        assertEquals(DustParticleData(RGBAColor(-1), 10.0f, type).scale, 4.0f)
        assertEquals(DustParticleData(RGBAColor(-1), 0.0f, type).scale, 0.01f)
        assertEquals(DustParticleData(RGBAColor(-1), 1.5f, type).scale, 1.5f)
    }
}
