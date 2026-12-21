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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.pack.PackDetector
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialList
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsAndAttributionScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.SignEditScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.social.PlayerOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.ExperimentalConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.ExperimentalDetailsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.ExperimentsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.FlatPresetsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.FlatWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SingleBiomeScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.creation.CreationPacks
import org.libreblock.singleplayer.creation.FlatSettings
import org.libreblock.data.registries.blocks.TestBlocks
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.nio.file.Files
import java.util.*

/** Where the screens put a title of an odd width: header titles truncate the halved difference, titles centred on a point halve both sides. */
@Test(groups = ["gui"])
class HeaderTitleTest {
    private val packs = CreationPacks(Files.createTempDirectory("header-title").also { it.toFile().deleteOnExit() }, PackDetector(SymlinkAllowList(null)))

    private val screens: Map<String, Pair<String, (GUIRenderer) -> Screen>> = mapOf(
        "option sub-screen" to Pair("options.accessibility.title") { AccessibilityMenu(it) },
        "key binds" to Pair("controls.keybinds.title") { KeyBindsScreen(it) },
        "credits" to Pair("credits_and_attribution.screen.title") { CreditsAndAttributionScreen(it) },
        "world options" to Pair("options.worldOptions.title") { WorldOptionsScreen(it, null) },
        "player options" to Pair("gui.player_options.title") { PlayerOptionsScreen(it, SocialList.Entry(UUID(1, 2), "Player1")) {} },
        "superflat" to Pair("createWorld.customize.flat.title") { FlatWorldScreen(it, FlatSettings.default()) {} },
        "experiments" to Pair("selectWorld.experiments") { ExperimentsScreen(it, packs, listOf("vanilla")) {} },
        "experiment details" to Pair("selectWorld.experimental.details.title") { ExperimentalDetailsScreen(it, emptyList(), packs) },
        "sign" to Pair("sign.edit") { sign(it) },
        "options" to Pair("options.title") { OptionsMenu(it) },
        "language" to Pair("options.language.title") { LanguageSettingsMenu(it) },
        "single biome" to Pair("createWorld.customize.buffet.title") { SingleBiomeScreen(it, minecraft("desert")) {} },
        "experimental confirmation" to Pair("selectWorld.experimental.title") { ExperimentalConfirmScreen(it, listOf("vanilla"), packs) {} },
        "superflat presets" to Pair("createWorld.customize.presets.title") { FlatPresetsScreen(it, FlatWorldScreen(it, FlatSettings.default()) {}) },
    )

    private fun sign(gui: GUIRenderer): Screen {
        val session = gui.context.session!!
        val state = session.registries.block[minecraft("oak_sign")]?.states?.default ?: TestBlocks.TestBlock(minecraft("oak_sign")).states.default
        val position = BlockPosition(0, 0, 0)
        return SignEditScreen(gui, position, SignSides.FRONT, SignBlockEntity(session, position, state))
    }

    private fun titles(width: Int): Map<String, Int> = screens.mapValues { (name, screen) ->
        val (key, create) = screen
        val session = createSession()
        session.language = LanguageFile("test", Namespaces.MINECRAFT, mutableMapOf(key to TITLE))
        val gui = GuiRenderTestUtil.create(session, Vec2f(width, 270))
        gui.context.font.language = { session.languageOrNull }
        gui.context.profile = session.profiles.rendering
        val textures = gui.context.textures
        textures::skins.forceSet(SkinManager(textures).apply { this::default.forceSet(DefaultSkinProvider(textures.dynamic)) })
        val title = TextComponent(TITLE)
        assertEquals(HudCanvas.width(gui, title), WIDTH)
        val plain = RecordingGuiConsumer().also { HudCanvas(gui, Vec2f.EMPTY, it, null).text(title, 0, 0) }.chars
        val drawn = RecordingGuiConsumer().also { create(gui).forceRender(Vec2f.EMPTY, it, null) }.chars
        val x = drawn.windowed(plain.size).firstNotNullOfOrNull { chars ->
            val offset = chars[0].start - plain[0].start
            offset.x.toInt().takeIf { chars.indices.all { index -> chars[index].start - plain[index].start == offset && chars[index].end - plain[index].end == offset } }
        }
        x ?: throw AssertionError("no title on $name")
    }

    fun `header titles on an even gui width`() {
        assertEquals(titles(480), screens.keys.associateWith { if (it == "superflat presets") 240 - WIDTH / 2 else (480 - WIDTH) / 2 })
    }

    /** On an odd width the stack a title shares with wider widgets truncates first. */
    fun `header titles on an odd gui width`() {
        val stacks = mapOf("options" to 308, "language" to 200, "single biome" to 200, "experimental confirmation" to 310)
        assertEquals(titles(427), screens.keys.associateWith { name -> stacks[name]?.let { (427 - it) / 2 + (it - WIDTH) / 2 } ?: ((427 - WIDTH) / 2) })
    }

    private companion object {
        const val TITLE = "cyyy"
        const val WIDTH = 37
    }
}
