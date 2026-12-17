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

package org.libreblock.data.builtin

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.SoundCategories
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptions
import org.libreblock.gui.rendering.sound.FakeSoundBackend
import org.libreblock.gui.rendering.sound.SoundEngine
import org.libreblock.gui.rendering.sound.SoundManager
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Table and test vectors of spec `data/sound-subtitles`. */
class SoundSubtitlesTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }
    }

    private fun keys(vararg events: String) = events.map { SoundSubtitles[it] }

    @Test
    fun `counts over the registry`() {
        val keys = BuiltinRegistries["sound_event"].entries.mapNotNull { SoundSubtitles[it.path] }
        assertEquals(1947, keys.size)
        assertEquals(2049 - 102, keys.size)
        assertEquals(996, keys.toSet().size)
        assertEquals(listOf(135, 123, 123, 135, 173), listOf("break", "fall", "hit", "place", "footsteps").map { action -> keys.count { it == "subtitles.block.generic.$action" } })
    }

    @Test
    fun `block actions`() {
        assertEquals(listOf("break", "fall", "hit", "place", "footsteps").map { "subtitles.block.generic.$it" }, keys("block.wood.break", "block.wood.fall", "block.wood.hit", "block.wood.place", "block.wood.step"))
        assertEquals(listOf("subtitles.block.generic.hit"), keys("block.bamboo_sapling.hit"))
        assertEquals(listOf(null, null), keys("block.fungus.fall", "block.lodestone.step"))
        assertEquals(listOf("subtitles.block.generic.footsteps", "subtitles.block.generic.fall"), keys("block.fungus.step", "block.lodestone.fall"))
        assertEquals(listOf("subtitles.block.straw_bed.break_leave"), keys("block.straw_bed.break_leave"))
        assertEquals(listOf("subtitles.block.generic.place", "subtitles.block.generic.place"), keys("block.cactus_flower.place", "block.dried_ghast.place"))
    }

    @Test
    fun `shared and renamed keys`() {
        assertEquals(listOf("subtitles.block.generic.footsteps", "subtitles.block.generic.footsteps", null, null), keys("entity.pig.step", "entity.wolf.step", "entity.parrot.step", "entity.baby_chicken.step"))
        assertEquals(listOf("subtitles.block.generic.break", "subtitles.entity.armor_stand.fall"), keys("entity.armor_stand.break", "entity.armor_stand.fall"))
        assertEquals(listOf("subtitles.entity.allay.ambient_with_item", "subtitles.block.beacon.power_select"), keys("entity.allay.ambient_with_item", "block.beacon.power_select"))
        assertEquals(listOf("subtitles.block.button.click", "subtitles.block.button.click"), keys("block.wooden_button.click_on", "block.stone_button.click_off"))
        assertEquals(listOf("subtitles.block.copper_chest.open", "subtitles.block.chest.open"), keys("block.copper_chest_oxidized.open", "block.ender_chest.open"))
        assertEquals(listOf("subtitles.block.note_block.note", "subtitles.entity.creeper.primed", "subtitles.entity.zombie.ambient"), keys("block.note_block.trumpet_oxidized", "block.note_block.imitate.creeper", "block.note_block.imitate.zombie"))
        assertEquals(listOf("subtitles.chiseled_bookshelf.take_enchanted"), keys("block.chiseled_bookshelf.pickup.enchanted"))
        assertEquals(listOf("subtitles.entity.generic.explode", "subtitles.entity.generic.explode"), keys("block.end_gateway.spawn", "entity.dragon_fireball.explode"))
        assertEquals(listOf("subtitles.block.potent_sulfur.geyser_eruption", null), keys("block.potent_sulfur.geyser_continuous_eruption", "block.potent_sulfur.geyser_eruption_active"))
        assertEquals(listOf("subtitles.entity.wolf.bark", "subtitles.entity.wolf.bark", "subtitles.entity.baby_wolf.ambient"), keys("entity.wolf_cute.ambient", "entity.wolf.ambient", "entity.baby_wolf.ambient"))
        assertEquals(listOf("subtitles.entity.cat.ambient", "subtitles.entity.baby_cat.ambient", "subtitles.entity.cat.hurt"), keys("entity.cat_royal.purreow", "entity.baby_cat.purreow", "entity.ocelot.hurt"))
        assertEquals(listOf("subtitles.entity.goat.screaming.ambient", "subtitles.entity.goat.death"), keys("entity.goat.screaming.ambient", "entity.goat.screaming.death"))
        assertEquals(listOf("subtitles.entity.player.freeze_hurt", "subtitles.entity.player.attack.weak", "subtitles.entity.generic.splash", null), keys("entity.player.hurt_freeze", "entity.player.attack.nodamage", "entity.player.splash.high_speed", "entity.player.breath"))
        assertEquals(listOf("subtitles.entity.parrot.eats", "subtitles.entity.strider.idle", "subtitles.entity.generic.big_fall"), keys("entity.parrot.eat", "entity.strider.ambient", "entity.horse.land"))
        assertEquals(listOf("subtitles.entity.sulfur_cube.push", null), keys("entity.sulfur_cube.hot.push", "entity.sulfur_cube.squish"))
        assertEquals(listOf("subtitles.item.shears.shear", "subtitles.item.shears.snip"), keys("entity.sheep.shear", "item.shears.snip"))
        assertEquals(listOf("subtitles.item.goat_horn.play", "subtitles.item.goat_horn.play"), keys("item.goat_horn.sound.0", "item.goat_horn.sound.7"))
        assertEquals(listOf("subtitles.block.generic.place", "subtitles.entity.item.break", "subtitles.item.armor.equip"), keys("item.crop.plant", "item.shield.break", "item.armor.equip_generic"))
        assertEquals(listOf("subtitles.item.bucket.empty", "subtitles.item.bucket.fill", "subtitles.item.bucket.fill_fish"), keys("item.bucket.empty_lava", "item.bucket.fill_lava", "item.bucket.fill_fish"))
        assertEquals(listOf("subtitles.ambient.sound", null, null, null), keys("ambient.cave", "ambient.underwater.loop", "music.menu", "music_disc.13"))
        assertEquals(listOf(null, "subtitles.ui.loom.take_result", "subtitles.weather.rain"), keys("ui.button.click", "ui.loom.take_result", "weather.rain.above"))
    }

    @Test
    fun `captions merge by translated subtitle text`() {
        IntegratedLanguage.load("en_us")
        val events = listOf("block.wooden_door.open", "block.iron_door.close", "entity.arrow.hit", "item.crossbow.hit")
        val definitions = SoundManager().apply {
            add("minecraft", events.associateWith { mapOf("subtitle" to SoundSubtitles[it], "sounds" to listOf("a")) }) { true }
        }
        val captions = SoundCaptions<ChatComponent>()
        val engine = SoundEngine(definitions, FakeSoundBackend(), { 1.0f }, captions, { true }, translate = { IntegratedLanguage.LANGUAGE.forceTranslate(it) })
        for ((index, event) in events.withIndex()) {
            engine.play(SoundInstance.positioned(minecraft(event), SoundCategories.BLOCK, 1.0f, 1.0f, Random(0), Vec3d((index + 1).toDouble(), 0.0, 0.0)))
        }
        assertEquals(listOf("Door moves", "Arrow hits"), captions.captions.map { it.text.message })
        assertEquals(listOf(listOf(1.0, 2.0), listOf(3.0, 4.0)), captions.captions.map { caption -> caption.locations.map { it.location.x } })
    }

    @Test
    fun `default sounds keep the built-in keys`() {
        val file = mapOf(
            "block.wooden_door.open" to mapOf("replace" to true, "sounds" to listOf("libreblock:sounds/a.ogg")),
            "block.iron_door.close" to mapOf("replace" to true, "subtitle" to "custom.key", "sounds" to listOf("libreblock:sounds/b.ogg")),
            "music.game" to mapOf("replace" to true, "sounds" to listOf("libreblock:sounds/c.ogg")),
        )
        val manager = SoundManager().apply { add("minecraft", SoundSubtitles.fill(file)) { true } }
        assertEquals("subtitles.block.door.toggle", manager.subtitle(minecraft("block.wooden_door.open"))?.path)
        assertEquals("custom.key", manager.subtitle(minecraft("block.iron_door.close"))?.path)
        assertNull(manager.subtitle(minecraft("music.game")))
    }
}
