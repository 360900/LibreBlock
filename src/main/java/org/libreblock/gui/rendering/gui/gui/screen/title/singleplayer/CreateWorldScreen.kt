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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.WorldNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.layout.RowLayout
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.WorldStore

/**
 * World creation, the entry point of spec ui/world-create (part 2 of the world list). [recreation] prefills it for Re-Create (spec ui/world-list
 * statement 39); [leave] runs on Cancel, returning to the world list with a reload or to the title screen, and [created] after creating.
 */
class CreateWorldScreen(
    guiRenderer: GUIRenderer,
    private val store: WorldStore = WorldStore(),
    recreation: WorldRecreation? = null,
    private val created: (() -> Unit)? = null,
    private val leave: () -> Unit = { guiRenderer.gui.pop() },
) : Menu(guiRenderer, PREFERRED_WIDTH), EscapeHandler {
    private var gameMode = recreation?.gameMode?.takeIf { it != "hardcore" }?.replaceFirstChar { it.uppercase() } ?: "Survival"
    private var difficulty = recreation?.difficulty?.replaceFirstChar { it.uppercase() } ?: "Normal"
    private val hardcore = recreation?.gameMode == "hardcore"

    private val nameBox = TextBoxElement(guiRenderer, recreation?.name ?: "New World", translated("createWorld.name.placeholder"), maxLength = 64, onChangeCallback = { updateCreate() })
    private val seedBox = TextBoxElement(guiRenderer, recreation?.seed ?: "", translated("createWorld.seed.placeholder"), maxLength = 128)
    private val gameModeButton = ButtonElement(guiRenderer, gameModeText()) { cycleGameMode() }
    private val difficultyButton = ButtonElement(guiRenderer, difficultyText()) { cycleDifficulty() }
    private val worldTypeButton = ButtonElement(guiRenderer, translated("createWorld.worldType"), disabled = true) {}
    private val allowCommands = SwitchElement(guiRenderer, "createWorld.allowCommands".i18n(), recreation?.allowCommands ?: false, parent = null) {}
    private val createButton = ButtonElement(guiRenderer, "createWorld.create".i18n(), disabled = true) { create() }
    private val cancelButton = ButtonElement(guiRenderer, "gui.cancel".i18n()) { leave() }

    init {
        seedBox.narrationTitle = { WorldNarration.seedBox(it, it.tr("selectWorld.enterSeed"), seedBox.value) }
        this += TextElement(guiRenderer, "createWorld.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += label("createWorld.name".i18n())
        this += nameBox
        this += label("createWorld.seed".i18n())
        this += seedBox
        this += label(TextComponent(translated("createWorld.seed.hint")).color(ChatColors.GRAY))
        add(gameModeButton, difficultyButton)
        this += worldTypeButton
        this += TextElement(guiRenderer, TextComponent(translated("createWorld.worldType.unsupported")).color(ChatColors.GRAY), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += allowCommands
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 8.0f))
        add(createButton, cancelButton)
    }

    override fun tick() {
        super.tick()
        updateCreate()
    }

    private fun updateCreate() {
        createButton.disabled = nameBox.value.isBlank()
    }

    private fun cycleGameMode() {
        gameMode = GAME_MODES[(GAME_MODES.indexOf(gameMode) + 1) % GAME_MODES.size]
        gameModeButton.textElement.text = gameModeText()
    }

    private fun cycleDifficulty() {
        difficulty = DIFFICULTIES[(DIFFICULTIES.indexOf(difficulty) + 1) % DIFFICULTIES.size]
        difficultyButton.textElement.text = difficultyText()
    }

    private fun create() {
        val name = nameBox.value.trim()
        if (name.isEmpty()) return
        store.create(
            SingleplayerWorld(
                name = name,
                seed = seedBox.value.trim(),
                gameMode = gameMode,
                difficulty = difficulty,
                hardcore = hardcore,
                allowCommands = allowCommands.state,
            )
        )
        (created ?: leave)()
    }

    override fun onEscape() = leave()

    private fun gameModeText(): String = translated("createWorld.gameMode", gameMode)

    private fun difficultyText(): String = translated("createWorld.difficulty", difficulty)

    private fun label(text: Any) = RowLayout(guiRenderer).apply {
        this += TextElement(guiRenderer, text, background = null, properties = TextRenderProperties(HorizontalAlignments.LEFT))
    }

    companion object : GUIBuilder<LayoutedGUIElement<CreateWorldScreen>> {
        private const val PREFERRED_WIDTH = 320.0f
        private val GAME_MODES = listOf("Survival", "Creative", "Adventure", "Spectator")
        private val DIFFICULTIES = listOf("Peaceful", "Easy", "Normal", "Hard")

        fun open(guiRenderer: GUIRenderer) = guiRenderer.gui.push(this)

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(CreateWorldScreen(guiRenderer))
    }
}

private fun translated(key: String, vararg data: Any?): String = translated(libreblock(key), *data)

private fun translated(key: ResourceLocation, vararg data: Any?): String = IntegratedLanguage.LANGUAGE.forceTranslate(key, *data).message
