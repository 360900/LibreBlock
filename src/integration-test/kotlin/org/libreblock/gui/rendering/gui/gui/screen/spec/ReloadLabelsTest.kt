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

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.CloudSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ControlsSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.GUISettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.PackSelectionScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.VideoSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.GameRulesScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.ModsPacksScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.CreateWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.RecoveryScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SelectWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SingleBiomeScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.frame.WindowStartup
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.SingleplayerProfileManager
import org.libreblock.singleplayer.WorldStore
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path

/** Open screens read their labels, tooltips and hints again after a resource reload. */
@Test(groups = ["gui"])
class ReloadLabelsTest {
    private operator fun MemoryAssetsManager.set(path: String, content: String) = push(ResourceLocation.of(path), content)

    private fun renderer(): Pair<GUIRenderer, MemoryAssetsManager> {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val files = MemoryAssetsManager()
        val profiles = createProfiles()
        val renderer = GuiRenderTestUtil.create()
        renderer.context.profile = profiles.rendering
        renderer.context.environment = RenderEnvironment(profiles, SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this += files }, null)
        renderer.context::input.forceSet(InputManager(renderer.context))
        ScreenText.invalidate()
        return Pair(renderer, files)
    }

    private fun language(vararg entries: Pair<String, String>) = LanguageFile("test", Namespaces.MINECRAFT, mutableMapOf(*entries))

    private fun sessionRenderer(language: LanguageFile): Pair<GUIRenderer, PlaySession> {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        val session = createSession()
        session.language = language
        val renderer = GuiRenderTestUtil.create(session)
        renderer.context.profile = session.profiles.rendering
        ScreenText.invalidate()
        return Pair(renderer, session)
    }

    private fun tempDirectory(prefix: String): Path = Files.createTempDirectory(Files.createDirectories(Path.of("tmp")), prefix)

    private fun withStore(block: (WorldStore) -> Unit) {
        val previousPath = ProfileOptions.path
        val previousSaving = ProfileOptions.saving
        val previousHotReloading = ProfileOptions.hotReloading
        val config = tempDirectory("reload-labels-config-")
        val data = tempDirectory("reload-labels-worlds-")
        ProfileOptions.path = config
        ProfileOptions.saving = false
        ProfileOptions.hotReloading = false
        try {
            val store = WorldStore(data, SingleplayerProfileManager()).also { it.load() }
            block(store)
        } finally {
            ProfileOptions.path = previousPath
            ProfileOptions.saving = previousSaving
            ProfileOptions.hotReloading = previousHotReloading
            config.toFile().deleteRecursively()
            data.toFile().deleteRecursively()
        }
    }

    private fun menuElements(screen: Menu): List<Element> {
        val field = Menu::class.java.getDeclaredField("rows").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val rows = field.get(screen) as List<List<Element>>
        return rows.flatten()
    }

    private fun menuButtonMessages(screen: Menu) = menuElements(screen).filterIsInstance<AbstractButtonElement>().map { it.textElement.chatComponent.message }

    fun `title labels and icon tooltips follow a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:lang/en_us.json"] = """{"options.language.tooltip":"English language","options.accessibility.tooltip":"English access"}"""
            files["libreblock:lang/en_us.json"] = """{"menu.mods_packs":"English packs"}"""
            ScreenText.invalidate()
            val screen = TitleScreen(renderer, "Player", "26.4")
            assertEquals(screen.modsPacks.textElement.chatComponent.message, "English packs")
            assertEquals(screen.language.tooltip?.message, "English language")
            assertEquals(screen.accessibility.tooltip?.message, "English access")

            files["minecraft:lang/en_us.json"] = """{"options.language.tooltip":"Neue Sprache","options.accessibility.tooltip":"Neuer Zugang"}"""
            files["libreblock:lang/en_us.json"] = """{"menu.mods_packs":"Neue Pakete"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(screen.modsPacks.textElement.chatComponent.message, "Neue Pakete")
            assertEquals(screen.language.tooltip?.message, "Neue Sprache")
            assertEquals(screen.accessibility.tooltip?.message, "Neuer Zugang")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `language search hint follows a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:pack.mcmeta"] = """{"language":{"en_us":{"name":"English","region":"US"}}}"""
            files["minecraft:lang/en_us.json"] = """{"gui.language.search":"English search"}"""
            ScreenText.invalidate()
            val screen = LanguageSettingsMenu(renderer)
            assertEquals(screen.search.hint?.message, "English search")

            files["minecraft:lang/en_us.json"] = """{"gui.language.search":"Neue Suche"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(screen.search.hint?.message, "Neue Suche")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `option list title and rows follow a reload`() {
        val (renderer, files) = renderer()
        val option = GameOptionsManager.options.showSubtitles
        val previous = option.value
        try {
            option.set(true)
            files["minecraft:lang/en_us.json"] = "{}"
            ScreenText.invalidate()
            val screen = AccessibilityMenu(renderer)
            val subtitle = screen.widgets.filterIsInstance<AbstractButtonElement>().first { it.textElement.chatComponent.message.startsWith("Subtitles") }
            val blur = screen.widgets.filterIsInstance<SliderElement>().first { it.textElement.chatComponent.message.startsWith("Blur Behind Menus") }
            assertEquals(screen.narrationTitle, "Accessibility Settings")
            assertEquals(subtitle.textElement.chatComponent.message, "Subtitles: On")
            assertTrue(blur.textElement.chatComponent.message.startsWith("Blur Behind Menus: "), blur.textElement.chatComponent.message)

            files["minecraft:lang/en_us.json"] = """{"options.accessibility.title":"Barrierefreiheit","options.showSubtitles":"Untertitel","options.on":"AN","options.accessibility.menu_background_blurriness":"Unschaerfe","options.generic_value":"%s = %s"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(screen.narrationTitle, "Barrierefreiheit")
            assertEquals(subtitle.textElement.chatComponent.message, "Untertitel = AN")
            assertTrue(blur.textElement.chatComponent.message.startsWith("Unschaerfe = "), blur.textElement.chatComponent.message)
        } finally {
            option.set(previous)
            ScreenText.invalidate()
        }
    }

    fun `video settings labels follow a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:lang/en_us.json"] = "{}"
            ScreenText.invalidate()
            val screen = VideoSettingsMenu(renderer)
            val vsync = screen.widgets.filterIsInstance<AbstractButtonElement>().first { it.textElement.chatComponent.message.startsWith("VSync") }
            assertEquals(screen.narrationTitle, "Video Settings")
            assertEquals(vsync.textElement.chatComponent.message, "VSync: On")

            files["minecraft:lang/en_us.json"] = """{"options.videoTitle":"Video","options.vsync":"Bildsynchronisierung","options.on":"AN","options.off":"AUS","options.generic_value":"%s = %s"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(screen.narrationTitle, "Video")
            assertEquals(vsync.textElement.chatComponent.message, "Bildsynchronisierung = AN")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `video settings picks up new modes on the same monitor while open`() {
        val (renderer, _) = renderer()
        val window = renderer.context.window as DummyWindow
        val desktop = WindowStartup.VideoMode(1280, 720, 8, 8, 8, 60)
        val added = WindowStartup.VideoMode(1920, 1080, 8, 8, 8, 75)
        val resolution = GameOptionsManager.options.fullscreenResolution
        val previous = resolution.value
        try {
            resolution.set(null)
            window.monitor = 1L
            window.videoModes = listOf(desktop)
            val screen = VideoSettingsMenu(renderer)
            val slider = screen.widgets.filterIsInstance<SliderElement>().first()
            assertEquals(slider.max, 0.0)
            window.videoModes = listOf(desktop, added)
            screen.tick()
            assertSame(screen.widgets.filterIsInstance<SliderElement>().first(), slider)
            assertEquals(slider.max, 1.0)
            slider.value = slider.max
            assertTrue(slider.textElement.chatComponent.message.contains("1920"))
        } finally {
            resolution.set(previous)
        }
    }

    fun `popup title and message keep following a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:lang/en_us.json"] = """{"popup.title":"English title","popup.message":"English body"}"""
            ScreenText.invalidate()
            val screen = PopupScreen(renderer, null, ScreenText.tr(renderer.context, "popup.title"), ScreenText.tr(renderer.context, "popup.message"), listOf(TextComponent("Ok") to {}))
            val title = screen.widgets[0] as TextElement
            val message = screen.widgets[1] as TextElement
            assertEquals(title.chatComponent.message, "English title")
            assertTrue(title.chatComponent.legacy.contains("§l"), "the popup title is bold")
            assertEquals(message.chatComponent.message, "English body")

            files["minecraft:lang/en_us.json"] = """{"popup.title":"Neuer Titel","popup.message":"Neuer Text"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(title.chatComponent.message, "Neuer Titel")
            assertTrue(title.chatComponent.legacy.contains("§l"), "the popup title stays bold after the reload")
            assertEquals(message.chatComponent.message, "Neuer Text")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `multiplayer warning header and checkbox follow a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:lang/en_us.json"] = """{"multiplayerWarning.header":"English warning","multiplayerWarning.check":"English check"}"""
            ScreenText.invalidate()
            val screen = MultiplayerWarningScreen(renderer)
            val header = menuElements(screen).first() as TextElement
            val checkField = SwitchElement::class.java.getDeclaredField("textElement").apply { isAccessible = true }
            fun checkText() = (checkField.get(screen.check) as TextElement).chatComponent.message
            assertEquals(header.chatComponent.message, "English warning")
            assertTrue(header.chatComponent.legacy.contains("§l"))
            assertEquals(checkText(), "English check")

            files["minecraft:lang/en_us.json"] = """{"multiplayerWarning.header":"Neue Warnung","multiplayerWarning.check":"Neue Zustimmung"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(header.chatComponent.message, "Neue Warnung")
            assertTrue(header.chatComponent.legacy.contains("§l"))
            assertEquals(checkText(), "Neue Zustimmung")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `recovery screen title, message and issue lines follow a reload`() {
        val (renderer, files) = renderer()
        val folder = tempDirectory("reload-labels-recovery-")
        try {
            files["minecraft:lang/en_us.json"] = """{"recover_world.title":"Recover World","recover_world.message":"Folder %1${'$'}s has problems","recover_world.state_entry":"Last saved: %1${'$'}s","recover_world.state_entry.unknown":"Unknown","recover_world.issue.none":"No problems","recover_world.restore":"Restore","recover_world.no_fallback":"No fallback","recover_world.bug_tracker":"Report","gui.back":"Back"}"""
            ScreenText.invalidate()
            val screen = RecoveryScreen(renderer, folder, "world", {}, {}, {})
            assertEquals(screen.title.plain, "Recover World")
            assertTrue(screen.title.legacy.contains("§l"))
            assertTrue(screen.message.plain.startsWith("Folder world has problems"), screen.message.plain)
            assertTrue(screen.issues.first().plain.startsWith("Last saved: Unknown"), screen.issues.first().plain)

            files["minecraft:lang/en_us.json"] = """{"recover_world.title":"Welt wiederherstellen","recover_world.message":"Ordner %1${'$'}s hat Probleme","recover_world.state_entry":"Gespeichert: %1${'$'}s","recover_world.state_entry.unknown":"Unbekannt","recover_world.issue.none":"Keine Probleme"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(screen.title.plain, "Welt wiederherstellen")
            assertTrue(screen.title.legacy.contains("§l"))
            assertTrue(screen.message.plain.startsWith("Ordner world hat Probleme"), screen.message.plain)
            assertTrue(screen.issues.first().plain.startsWith("Gespeichert: Unbekannt"), screen.issues.first().plain)
        } finally {
            Files.deleteIfExists(folder)
            ScreenText.invalidate()
        }
    }

    fun `game rules creation categories and rule names follow a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:lang/en_us.json"] = """{"editGamerule.title":"Game Rules","gui.game_rule.search":"Search","gamerule.category.minecraft.chat":"Chat","gamerule.minecraft.command_block_output":"Command output"}"""
            ScreenText.invalidate()
            val rules = GameRules.enabled(setOf(minecraft("vanilla"))).associateWith { it.default }
            val screen = GameRulesScreen(renderer, GameRulesScreen.Creation(rules) {})
            val header = screen.rows.filterIsInstance<GameRulesScreen.Row.Header>().first()
            val rule = screen.rows.filterIsInstance<GameRulesScreen.Row.Rule>().first { it.rule.id == "command_block_output" }
            assertEquals(header.element.text.message, "Chat")
            assertEquals(rule.lines, listOf("Command output"))

            files["minecraft:lang/en_us.json"] = """{"editGamerule.title":"Spielregeln","gui.game_rule.search":"Suche","gamerule.category.minecraft.chat":"Chat DE","gamerule.minecraft.command_block_output":"Befehlsausgabe"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(header.element.text.message, "Chat DE")
            assertEquals(rule.lines, listOf("Befehlsausgabe"))
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `keybinds and options rows follow a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:lang/en_us.json"] = """{"controls.keybinds.title":"Key Binds","controls.title":"Controls","controls.reset":"Reset","controls.resetAll":"Reset Keys","gui.done":"Done","key.category.minecraft.movement":"Movement","key.forward":"Walk Forward","key.left":"Strafe Left","key.back":"Walk Backward","key.right":"Strafe Right","key.jump":"Jump","key.sneak":"Sneak","key.sprint":"Sprint","key.attack":"Attack","key.use":"Use","narrator.controls.reset":"Reset %s","options.mouse_settings":"Mouse Settings","controls.keybinds":"Key Binds","options.key.hold":"Hold","options.key.toggle":"Toggle","options.autoJump":"Auto-Jump","options.sprintWindow":"Sprint Window","options.quitShortcuts":"Quit Shortcuts","options.operatorItemsTab":"Operator Items Tab","options.generic_value":"%s = %s","options.on":"On","options.off":"Off","menu.options.gui.title":"GUI Settings","menu.options.gui.hud_scale":"HUD Scale","options.guiScale.auto":"Auto"}"""
            ScreenText.invalidate()
            val binds = KeyBindsScreen(renderer)
            val movement = binds.rows.filterIsInstance<KeyBindsScreen.Row.Category>().first { it.category.name == "MOVEMENT" }
            val movementHeader = movement.element as OptionsListScreen.HeaderElement
            fun movementKeys() = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().filter { it.entry.category == movement.category }
            val keys = movementKeys()
            assertEquals(movementHeader.text.message, "Movement")
            assertEquals(binds.done.textElement.chatComponent.message, "Done")
            assertEquals(keys.first().entry.id, "key.jump")
            binds.focus(movementHeader)

            val controls = ControlsSettingsMenu(renderer)
            val sneak = controls.widgets.filterIsInstance<AbstractButtonElement>().first { it.textElement.chatComponent.message.startsWith("Sneak") }
            val autoJump = controls.widgets.filterIsInstance<AbstractButtonElement>().first { it.textElement.chatComponent.message.startsWith("Auto-Jump") }
            assertEquals(sneak.textElement.chatComponent.message, "Sneak = Hold")
            assertEquals(autoJump.textElement.chatComponent.message, "Auto-Jump = Off")

            val gui = GUISettingsMenu(renderer)
            val hudScale = gui.widgets.filterIsInstance<AbstractButtonElement>().first { it.textElement.chatComponent.message.startsWith("HUD Scale") }
            assertEquals(hudScale.textElement.chatComponent.message, "HUD Scale = Auto")

            files["minecraft:lang/en_us.json"] = """{"controls.keybinds.title":"Tasten","controls.title":"Steuerung","controls.reset":"Zuruecksetzen","controls.resetAll":"Alle zuruecksetzen","gui.done":"Fertig","key.category.minecraft.movement":"Bewegung","key.forward":"Vorwaerts","key.left":"Nach links","key.back":"Rueckwaerts","key.right":"Nach rechts","key.jump":"Springen","key.sneak":"Schleichen","key.sprint":"Sprinten","key.attack":"Angriff","key.use":"Benutzen","narrator.controls.reset":"%s zuruecksetzen","options.mouse_settings":"Mauseinstellungen","controls.keybinds":"Tastenbelegung","options.key.hold":"Halten","options.key.toggle":"Umschalten","options.autoJump":"Auto-Sprung","options.sprintWindow":"Sprintfenster","options.quitShortcuts":"Schnelltasten","options.operatorItemsTab":"Operator-Tab","options.generic_value":"%s = %s","options.on":"An","options.off":"Aus","menu.options.gui.title":"GUI-Einstellungen","menu.options.gui.hud_scale":"HUD-Groesse","options.guiScale.auto":"Auto"}"""
            ScreenText.invalidate()
            binds.tick()
            controls.tick()
            gui.tick()
            assertEquals(movementHeader.text.message, "Bewegung")
            assertEquals(binds.done.textElement.chatComponent.message, "Fertig")
            val reordered = movementKeys()
            assertEquals(reordered.first().entry.id, "key.left")
            assertEquals(reordered.last().entry.id, "key.forward")
            assertSame(reordered.first(), keys.single { it.entry.id == "key.left" })
            assertSame(binds.focusedElement, movementHeader)
            binds.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            assertSame(binds.focusedElement, reordered.first().change)
            assertEquals(controls.narrationTitle, "Steuerung")
            assertEquals(sneak.textElement.chatComponent.message, "Schleichen = Halten")
            assertEquals(autoJump.textElement.chatComponent.message, "Auto-Sprung = Aus")
            assertEquals(gui.narrationTitle, "GUI-Einstellungen")
            assertEquals(hudScale.textElement.chatComponent.message, "HUD-Groesse = Auto")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `create world seed hint follows a reload`() {
        val (renderer, files) = renderer()
        withStore { store ->
            try {
                files["minecraft:lang/en_us.json"] = """{"selectWorld.seedInfo":"English seed hint"}"""
                ScreenText.invalidate()
                val screen = CreateWorldScreen(renderer, store)
                screen.selectTab(CreateWorldScreen.Tab.WORLD, sound = false)
                assertEquals(screen.seed.placeholder, "English seed hint")
                assertNull(screen.seed.hint)
                screen.seed.value = "123"

                files["minecraft:lang/en_us.json"] = """{"selectWorld.seedInfo":"Neuer Samenhinweis"}"""
                ScreenText.invalidate()
                screen.tick()
                assertEquals(screen.seed.placeholder, "Neuer Samenhinweis")
                assertNull(screen.seed.hint)
                assertEquals(screen.seed.value, "123")
            } finally {
                ScreenText.invalidate()
            }
        }
    }

    fun `world options labels follow a reload`() {
        val old = language(
            "options.worldOptions.title" to "World Options",
            "options.worldOptions.general.title" to "General",
            "options.difficulty" to "Difficulty",
            "options.difficulty.normal" to "Normal",
            "options.generic_value" to "%s: %s",
            "editGamerule.inGame.disabled.tooltip" to "Only game masters",
            "menu.multiplayerOptions.applyChanges" to "Apply Changes",
            "gui.cancel" to "Cancel",
        )
        val (renderer, session) = sessionRenderer(old)
        try {
            session.player.permissionLevel = 0
            val screen = WorldOptionsScreen(renderer, null)
            val header = screen.widgets.first() as OptionsListScreen.HeaderElement
            assertEquals(header.text.message, "General")
            assertEquals(screen.narrationTitle, "World Options")
            assertEquals(screen.difficulty.textElement.chatComponent.message, "Difficulty: Normal")
            assertEquals(screen.gameRules.tooltip?.message, "Only game masters")
            assertEquals(screen.apply.textElement.chatComponent.message, "Apply Changes")
            assertEquals(screen.cancel.textElement.chatComponent.message, "Cancel")

            session.language = language(
                "options.worldOptions.title" to "Weltoptionen",
                "options.worldOptions.general.title" to "Allgemein",
                "options.difficulty" to "Schwierigkeit",
                "options.difficulty.normal" to "Normal",
                "options.generic_value" to "%s = %s",
                "editGamerule.inGame.disabled.tooltip" to "Nur Spielleiter",
                "menu.multiplayerOptions.applyChanges" to "Aenderungen uebernehmen",
                "gui.cancel" to "Abbrechen",
            )
            ScreenText.invalidate()
            screen.tick()
            assertEquals(header.text.message, "Allgemein")
            assertEquals(screen.narrationTitle, "Weltoptionen")
            assertEquals(screen.difficulty.textElement.chatComponent.message, "Schwierigkeit = Normal")
            assertEquals(screen.gameRules.tooltip?.message, "Nur Spielleiter")
            assertEquals(screen.apply.textElement.chatComponent.message, "Aenderungen uebernehmen")
            assertEquals(screen.cancel.textElement.chatComponent.message, "Abbrechen")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `pack selection labels follow a reload`() {
        val (renderer, files) = renderer()
        val directory = tempDirectory("reload-labels-packs-")
        val target = object : PackSelectionScreen.Target("resourcePack.title") {
            override val repository = PackRepository(emptyList())
            override val folder: Path = directory
            override fun openFolder() = Unit
            override fun commit() = Unit
        }
        var screen: PackSelectionScreen? = null
        try {
            files["minecraft:lang/en_us.json"] = """{"resourcePack.title":"Resource Packs","pack.dropInfo":"Drop packs","gui.packSelection.search":"Search packs","pack.available.title":"Available","pack.selected.title":"Selected","pack.openFolder":"Open Pack Folder","pack.folderInfo":"Folder","gui.done":"Done"}"""
            ScreenText.invalidate()
            screen = PackSelectionScreen(renderer, target)
            assertEquals(screen.narrationTitle, "Resource Packs")
            assertEquals(screen.search.hint?.message, "Search packs")
            assertEquals(screen.done.textElement.chatComponent.message, "Done")

            files["minecraft:lang/en_us.json"] = """{"resourcePack.title":"Ressourcenpakete","pack.dropInfo":"Pakete hierher ziehen","gui.packSelection.search":"Pakete suchen","pack.available.title":"Verfuegbar","pack.selected.title":"Ausgewaehlt","pack.openFolder":"Paketordner oeffnen","pack.folderInfo":"Ordner","gui.done":"Fertig"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(screen.narrationTitle, "Ressourcenpakete")
            assertEquals(screen.search.hint?.message, "Pakete suchen")
            assertEquals(screen.done.textElement.chatComponent.message, "Fertig")
        } finally {
            screen?.leave()
            directory.toFile().deleteRecursively()
            ScreenText.invalidate()
        }
    }

    fun `social screen labels follow a reload`() {
        val old = language(
            "gui.player_interactions.title" to "Players",
            "gui.player_interactions.search" to "Search players",
        )
        val (renderer, session) = sessionRenderer(old)
        try {
            val screen = SocialInteractionsScreen(renderer)
            val search = screen.widgets.filterIsInstance<TextBoxElement>().first()
            assertEquals(screen.narrationTitle, "Players")
            assertEquals(search.hint?.message, "Search players")

            session.language = language(
                "gui.player_interactions.title" to "Spieler",
                "gui.player_interactions.search" to "Spieler suchen",
            )
            ScreenText.invalidate()
            screen.tick()
            assertEquals(screen.narrationTitle, "Spieler")
            assertEquals(search.hint?.message, "Spieler suchen")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `world list labels follow a reload`() {
        val (renderer, files) = renderer()
        withStore { store ->
            try {
                files["minecraft:lang/en_us.json"] = """{"selectWorld.title":"Select World","gui.selectWorld.search":"Search worlds","selectWorld.select":"Play Selected World","selectWorld.create":"Create New World","selectWorld.edit":"Edit","selectWorld.delete":"Delete","selectWorld.recreate":"Recreate","gui.back":"Back"}"""
                ScreenText.invalidate()
                val screen = SelectWorldScreen(renderer, store)
                assertEquals(screen.narrationTitle, "Select World")
                assertEquals(screen.search.hint?.message, "Search worlds")

                files["minecraft:lang/en_us.json"] = """{"selectWorld.title":"Welt auswaehlen","gui.selectWorld.search":"Welt suchen","selectWorld.select":"Welt spielen","selectWorld.create":"Neue Welt","selectWorld.edit":"Bearbeiten","selectWorld.delete":"Loeschen","selectWorld.recreate":"Neu erstellen","gui.back":"Zurueck"}"""
                ScreenText.invalidate()
                screen.tick()
                assertEquals(screen.narrationTitle, "Welt auswaehlen")
                assertEquals(screen.search.hint?.message, "Welt suchen")
                assertEquals(screen.play.textElement.chatComponent.message, "Welt spielen")
            } finally {
                ScreenText.invalidate()
            }
        }
    }

    fun `single biome labels follow a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:lang/en_us.json"] = """{"createWorld.customize.buffet.title":"Single Biome Options","createWorld.customize.buffet.search":"Search","gui.done":"Done","gui.cancel":"Cancel"}"""
            ScreenText.invalidate()
            val screen = SingleBiomeScreen(renderer, minecraft("plains"), listOf(minecraft("plains"))) {}
            assertEquals(screen.narrationTitle, "Single Biome Options")
            assertEquals(screen.search.hint?.message, "Search")
            assertEquals(screen.doneButton.textElement.chatComponent.message, "Done")

            files["minecraft:lang/en_us.json"] = """{"createWorld.customize.buffet.title":"Einzelbiom","createWorld.customize.buffet.search":"Biom suchen","gui.done":"Fertig","gui.cancel":"Abbrechen"}"""
            ScreenText.invalidate()
            screen.tick()
            assertEquals(screen.narrationTitle, "Einzelbiom")
            assertEquals(screen.search.hint?.message, "Biom suchen")
            assertEquals(screen.doneButton.textElement.chatComponent.message, "Fertig")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `cloud and mods labels follow a reload`() {
        val (renderer, files) = renderer()
        try {
            files["minecraft:lang/en_us.json"] = """{"options.on":"On","options.off":"Off","gui.done":"Done"}"""
            files["libreblock:lang/en_us.json"] = """{"menu.options.clouds.title":"Cloud Settings","menu.options.clouds.enabled":"Clouds","menu.options.clouds.flat":"Flat Clouds","menu.options.clouds.movement":"Cloud Movement","menu.options.clouds.max_distance":"Max Distance","menu.options.clouds.max_distance.unlimited":"Unlimited","menu.options.clouds.layers":"Cloud Layers","menu.mods_packs":"Mods & Packs","mods_packs.tab.mods":"Mods","mods_packs.tab.packs":"Resource Packs","mods_packs.no_mods":"No mods installed"}"""
            ScreenText.invalidate()
            val cloud = CloudSettingsMenu(renderer)
            val cloudElements = menuElements(cloud)
            val cloudTitle = cloudElements.filterIsInstance<TextElement>().single()
            val cloudButtons = cloudElements.filterIsInstance<AbstractButtonElement>()
            val cloudSliders = cloudElements.filterIsInstance<SliderElement>()
            assertEquals(cloudTitle.chatComponent.message, "Cloud Settings")
            assertTrue(cloudButtons.any { it.textElement.chatComponent.message == "Clouds: On" })
            assertTrue(cloudButtons.any { it.textElement.chatComponent.message == "Flat Clouds: On" || it.textElement.chatComponent.message == "Flat Clouds: Off" })
            assertTrue(cloudButtons.any { it.textElement.chatComponent.message == "Done" })
            assertTrue(cloudSliders.any { it.textElement.chatComponent.message.startsWith("Cloud Layers: ") })

            val mods = ModsPacksScreen(renderer)
            assertEquals(mods.narrationTitle, "Mods & Packs")
            assertTrue(menuButtonMessages(mods).any { it == "» Mods «" })
            assertTrue(menuButtonMessages(mods).any { it == "Resource Packs" })
            assertTrue(menuButtonMessages(mods).any { it == "Done" })

            files["minecraft:lang/en_us.json"] = """{"options.on":"AN","options.off":"AUS","gui.done":"Fertig"}"""
            files["libreblock:lang/en_us.json"] = """{"menu.options.clouds.title":"Wolkeneinstellungen","menu.options.clouds.enabled":"Wolken","menu.options.clouds.flat":"Flache Wolken","menu.options.clouds.movement":"Wolkenbewegung","menu.options.clouds.max_distance":"Maximale Distanz","menu.options.clouds.max_distance.unlimited":"Unbegrenzt","menu.options.clouds.layers":"Wolkenschichten","menu.mods_packs":"Mods und Pakete","mods_packs.tab.mods":"Modifikationen","mods_packs.tab.packs":"Ressourcenpakete","mods_packs.no_mods":"Keine Mods installiert"}"""
            ScreenText.invalidate()
            cloud.tick()
            mods.tick()
            assertEquals(cloudTitle.chatComponent.message, "Wolkeneinstellungen")
            assertTrue(cloudButtons.any { it.textElement.chatComponent.message == "Wolken: AN" })
            assertTrue(cloudButtons.any { it.textElement.chatComponent.message == "Flache Wolken: AN" || it.textElement.chatComponent.message == "Flache Wolken: AUS" })
            assertTrue(cloudButtons.any { it.textElement.chatComponent.message == "Fertig" })
            assertTrue(cloudSliders.any { it.textElement.chatComponent.message.startsWith("Wolkenschichten: ") })
            assertEquals(mods.narrationTitle, "Mods und Pakete")
            assertTrue(menuButtonMessages(mods).any { it == "» Modifikationen «" })
            assertTrue(menuButtonMessages(mods).any { it == "Ressourcenpakete" })
            assertTrue(menuButtonMessages(mods).any { it == "Fertig" })
        } finally {
            ScreenText.invalidate()
        }
    }
}
