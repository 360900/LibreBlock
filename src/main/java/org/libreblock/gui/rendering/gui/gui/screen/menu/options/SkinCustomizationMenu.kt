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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/**
 * Skin Customization (spec ui/screens statement 47): the seven model parts, bits 0 to 6 of the mask, then Main Hand.
 * Part toggles are kept on the screen and written, saved and sent once when it closes; Main Hand applies, saves and sends at once.
 */
class SkinCustomizationMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.skinCustomisation.title")) {
    private val profile = guiRenderer.context.environment.profiles.session
    private val skin = profile.skin
    private val parts = listOf(skin::cape, skin::jacket, skin::leftSleeve, skin::rightSleeve, skin::leftPants, skin::rightPants, skin::hat)
    val mask = parts.map { it.get() }.toBooleanArray()

    init {
        small(*GameOptions.SKIN_PARTS.mapIndexed { index, name -> toggle(tr("options.modelPart.$name").message, { mask[index] }) { mask[index] = it } }.toTypedArray(), mainHand())
    }

    private fun mainHand(): ButtonElement {
        val caption = tr("options.mainHand").message
        fun text() = OptionsSpec.generic(caption, tr("options.mainHand.${profile.mainArm.name.lowercase()}").message, optionLabels)
        lateinit var button: ButtonElement
        button = ButtonElement(guiRenderer, text()) {
            profile.mainArm = if (profile.mainArm == Arms.LEFT) Arms.RIGHT else Arms.LEFT
            button.textElement.text = text()
        }
        fun arm(arm: Arms) = tr("options.mainHand.${arm.name.lowercase()}").message
        button.cycle = { CycleNarration(caption, arm(profile.mainArm), arm(if (profile.mainArm == Arms.LEFT) Arms.RIGHT else Arms.LEFT)) }
        return button
    }

    /** Writes the changed parts without saving each one; the save on close sends them in one client information packet. */
    fun applyParts() = GameOptionsManager.holdSaves {
        for ((index, part) in parts.withIndex()) if (part.get() != mask[index]) part.set(mask[index])
    }

    override fun onClose() {
        applyParts()
        super.onClose()
    }
}
