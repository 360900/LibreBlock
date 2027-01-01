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

package org.libreblock.gui.rendering.font

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.bidi.BidiUtil
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.gui.widgets.TextWrap
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Titles of container screens are never clipped, so our own texts have to end before what is beside them. */
@Test(groups = ["font"])
class ContainerTitleWidthTest {

    /** All of our languages with their texts; what one lacks is English. */
    private fun languages(): Map<String, Map<String, String>> {
        fun texts(code: String) = IntegratedAssets.DEFAULTS.getOrNull(minecraft("lang/$code.json"))?.readJsonObject()?.mapValues { it.value.toString() }
        val english = texts("en_us")!!
        val languages = IntegratedAssets.DEFAULTS.languages().keys.mapNotNull { code -> texts(code)?.let { code to english + it } }.toMap()
        assertTrue(languages.size > 100, "only ${languages.size} languages")
        return languages
    }

    fun `the creative search title ends before the search field in every language`() {
        val fonts = fonts()
        val wide = languages().mapNotNull { (code, texts) -> texts.getValue("itemGroup.search").takeIf { TextLayout.width(it, fonts) > FIELD_X - TITLE_X - GAP }?.let { code to it } }
        assertEquals(wide, emptyList<Any>())
    }

    fun `the beacon headings do not run into each other in any language`() {
        val fonts = fonts()
        val wide = languages().filterValues { texts ->
            val (primary, secondary) = listOf("primary", "secondary").map { TextLayout.width(texts.getValue("block.minecraft.beacon.$it"), fonts) }
            (primary + secondary) / 2 >= BEACON_SECONDARY_X - BEACON_PRIMARY_X
        }
        assertEquals(wide.keys, emptySet<String>())
    }

    fun `the merchant title does not run into the trades heading in any language`() {
        val fonts = fonts()
        val wide = ArrayList<String>()
        for ((code, texts) in languages()) {
            val trades = TextLayout.width(texts.getValue("merchant.trades"), fonts)
            for ((key, name) in texts) {
                if (!key.startsWith("entity.minecraft.villager.")) continue
                for (level in 1..5) {
                    val title = texts.getValue("merchant.title").replace("%1\$s", name).replace("%2\$s", texts.getValue("merchant.level.$level")).replaceFirst("%s", name).replaceFirst("%s", texts.getValue("merchant.level.$level"))
                    if ((trades + TextLayout.width(title, fonts)) / 2 >= MERCHANT_TITLE_X - TRADES_X) wide += "$code: $title"
                }
            }
        }
        assertEquals(wide, emptyList<String>())
    }

    /**
     * Container titles are drawn past their window, but at the smallest window with the largest scale they still have to be on the screen.
     * Prints those wider than their window with TITLES=1.
     */
    fun `every container title stays on the smallest screen in every language`() {
        val fonts = fonts()
        val beyondWindow = ArrayList<String>()
        val beyondScreen = ArrayList<String>()
        for ((code, texts) in languages()) for ((key, title) in CONTAINERS.flatMap { (title, keys) -> keys.filter { it in texts }.map { it to title } }) {
            val width = TextLayout.width(texts.getValue(key), fonts)
            val start = if (title.centred) (title.window - width) / 2 else title.x
            val line = "$code $key ${width.toInt()}: ${texts.getValue(key)}"
            if (start < 0 || start + width > title.window) beyondWindow += line
            val left = (SMALLEST - title.window) / 2
            if (left + start < 0 || left + start + width > SMALLEST) beyondScreen += line
        }
        if (System.getenv("TITLES") != null) println("beyond the window:\n" + beyondWindow.joinToString("\n"))
        assertEquals(beyondScreen, emptyList<String>())
    }

    /** Menu titles are one centred line. */
    fun `every menu title fits the smallest screen in every language`() {
        val fonts = fonts()
        val english = languages().getValue("en_us")
        assertEquals(MENUS.filter { it !in english }, emptyList<String>())
        val wide = languages().flatMap { (code, texts) -> MENUS.mapNotNull { key -> TextLayout.width(texts.getValue(key), fonts).takeIf { it > SMALLEST }?.let { "$code $key ${it.toInt()}: ${texts.getValue(key)}" } } }
        assertEquals(wide, emptyList<String>())
    }

    /** In every language that has the text, also with joined letters: no line is drawn wider than the panel's, and the panel stays below the logo of the smallest screen. */
    fun `the welcome text fits the onboarding panel`() {
        val fonts = fonts()
        val glyphs = GlyphWidths { fonts.default[it]?.advance ?: 0.0f }
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val wrap = AccessibilityOnboardingScreen.WRAP
        assertEquals(wrap, 366)
        var checked = 0
        for (code in IntegratedAssets.DEFAULTS.languages().keys) {
            val message = IntegratedAssets.DEFAULT.getOrNull(libreblock("language/$code.lang"))?.bufferedReader()?.use(LanguageUtil::loadLanguage)?.get("accessibility.onboarding.screen.title") ?: continue
            checked++
            val lines = AccessibilityOnboardingScreen.wrap(message, wrap, glyphs)
            val panel = AccessibilityOnboardingScreen.layout(SMALLEST, 240, lines.size).panel
            val logoBottom = AccessibilityOnboardingScreen.LOGO_Y + (ScreenSpec.Title.LOGO_ICON + 1) * ScreenSpec.Title.LOGO_SCALE
            assertTrue(panel.y >= logoBottom, "$code: the logo overlaps the ${lines.size} lines of the welcome panel")
            if (BidiUtil.shape(message).let { it == null || it == message }) assertEquals(lines, TextWrap.lines(message, wrap, glyphs), code)
            for (line in lines) {
                val drawn = BidiUtil.visual(listOf(line to Unit), false).sumOf { glyphs.advance(it.codePoint).toDouble() }
                assertTrue(drawn <= wrap, "$code: $line is $drawn wide")
            }
        }
        assertTrue(checked >= 14, "$checked languages")
    }

    fun `both Russian server listing states and the onboarding accessibility label fit`() {
        val fonts = fonts()
        val russian = IntegratedAssets.DEFAULTS[minecraft("lang/ru_ru.json")].readJsonObject()
        val labels = OptionsSpec.Labels { key, args -> PlaceholderUtil.format(russian.getValue(key).toString(), data = args).message }
        val buttonWidth = ScreenSpec.BUTTON_WIDTH - 2 * ScrollingLabel.MARGIN
        val listing = russian.getValue("options.allowServerListing").toString()
        for (enabled in listOf(false, true)) {
            val label = OptionsSpec.onOff(listing, enabled, labels)
            assertTrue(TextLayout.width(label, fonts) <= buttonWidth, label)
        }
        val accessibility = russian.getValue("accessibility.onboarding.accessibility.button").toString()
        val iconLabelWidth = ScreenSpec.BUTTON_WIDTH - 15 - 4 - ScrollingLabel.MARGIN
        assertTrue(TextLayout.width(accessibility, fonts) <= iconLabelWidth, accessibility)
    }

    private class Title(val x: Int = TITLE_X, val window: Int = 176, val centred: Boolean = false)

    private fun fonts(): FontManager {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load(null)
        val session = SessionTestUtil.createSession()
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(session.version.packFormat)))
        assets += IntegratedAssets.DEFAULTS
        assets += MemoryAssetsManager().apply { push(minecraft("font/glyph_sizes.bin"), ByteArray(0)) }
        session::assets.forceSet(assets)

        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        return FontManager.create(context, SimpleLatch(0))
    }

    private companion object {
        /** The width of the GUI at the smallest window, which allows no larger scale than 1 */
        const val SMALLEST = 320

        private val CONTAINERS = mapOf(
            Title() to listOf(
                "container.chest", "container.chestDouble", "container.barrel", "container.enderchest", "container.minecart", "container.shulkerBox", "container.hopper", "container.grindstone_title",
                "container.loom", "container.stonecutter", "container.cartography_table", "container.enchant", "container.inventory",
                "entity.minecraft.chest_minecart", "entity.minecraft.hopper_minecart", "entity.minecraft.chest_boat", "entity.minecraft.bamboo_chest_raft",
            ) + listOf("acacia", "birch", "cherry", "dark_oak", "jungle", "mangrove", "oak", "pale_oak", "poplar", "spruce").map { "entity.minecraft.${it}_chest_boat" } +
                listOf("horse", "donkey", "mule", "llama", "trader_llama", "camel", "skeleton_horse", "zombie_horse", "nautilus", "zombie_nautilus").map { "entity.minecraft.$it" },
            Title(centred = true) to listOf("container.dispenser", "container.dropper", "container.crafter", "container.furnace", "container.blast_furnace", "container.smoker", "container.brewing"),
            Title(x = 29) to listOf("container.crafting"),
            Title(x = 97) to listOf("container.crafting"),
            Title(x = 44) to listOf("container.upgrade"),
            Title(x = 60) to listOf("container.repair"),
            Title(window = 195) to listOf("buildingBlocks", "coloredBlocks", "natural", "functional", "redstone", "tools", "combat", "foodAndDrink", "ingredients", "spawnEggs", "op", "hotbar", "search").map { "itemGroup.$it" },
        )
        private val MENUS = listOf(
            "accessibility.onboarding.screen.title", "controls.keybinds.title", "controls.title", "createWorld.customize.buffet.title", "createWorld.customize.flat.title", "createWorld.customize.presets.title",
            "credits_and_attribution.screen.title", "deathScreen.title", "deathScreen.title.hardcore", "difficulty.lock.title", "editGamerule.title", "editGamerule.inGame.discardChanges.title",
            "gui.advancements", "gui.stats", "gui.waitingForResponse.title", "hanging_sign.edit", "lanServer.title", "menu.game", "menu.paused", "multiplayer.title", "multiplayerWarning.header",
            "optimizeWorld.title", "options.accessibility.title", "options.chat.title", "options.font.title", "options.language.title", "options.mouse_settings.title",
            "options.skinCustomisation.title", "options.sounds.title", "options.title", "options.videoTitle", "options.worldOptions.title", "outOfMemory.title", "pack.incompatible.confirm.title", "recover_world.title",
            "resourcePack.title", "selectWorld.create", "selectWorld.edit.title", "selectWorld.experimental.details.title", "selectWorld.experimental.title", "selectWorld.experiments", "selectWorld.title",
            "selectWorld.warning.lowDiskSpace.title", "sign.edit", "telemetry_info.screen.title", "upgradeWorld.title",
        )

        const val TITLE_X = 8
        const val FIELD_X = 82

        /** The frame around the field */
        const val GAP = 2

        /** Centres of the headings */
        const val BEACON_PRIMARY_X = 62
        const val BEACON_SECONDARY_X = 169
        const val TRADES_X = 53
        const val MERCHANT_TITLE_X = 187
    }
}
