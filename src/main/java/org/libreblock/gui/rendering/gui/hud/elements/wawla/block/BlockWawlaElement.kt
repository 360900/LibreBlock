/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.wawla.block

import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.registries.blocks.wawla.BlockWawlaProvider
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ChatComponentUtil.removeTrailingNewlines
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.hud.elements.wawla.WawlaElement
import org.libreblock.gui.rendering.gui.hud.elements.wawla.WawlaHUDElement

class BlockWawlaElement(wawla: WawlaHUDElement, val target: BlockTarget) : WawlaElement(wawla) {
    override val elements: List<Element?> = listOf(
        createName(),
        createAdditionalInformation(),
        createIdentifierElement(target.state.block),
        createMod(),
        WawlaBreakProgressElement(this),
    )

    init {
        parent = wawla
        forceSilentApply()
    }

    private fun createName(): TextElement {
        return createNameElement(null, target.state.block.translationKey, ChatComponent.of(target.state.block.identifier))
    }

    private fun createMod(): TextElement? {
        val namespace = target.state.block.identifier.namespace
        if (namespace == Namespaces.DEFAULT) {
            return null
        }
        return TextElement(guiRenderer, TextComponent(namespace).color(ChatColors.BLUE), background = null)
    }

    private fun createAdditionalInformation(): TextElement? {
        val component = BaseComponent()

        if (target.state.block is BlockWawlaProvider) {
            component += target.state.block.getWawlaInformation(context.requireSession(), target)
            component += "\n"
        }
        if (target.entity is BlockWawlaProvider) {
            component += target.entity.getWawlaInformation(context.requireSession(), target)
            component += "\n"
        }

        component.removeTrailingNewlines()

        if (component.parts.isEmpty()) return null

        component.setFallbackColor(ChatColors.GRAY)

        return TextElement(guiRenderer, component, background = null)
    }
}
