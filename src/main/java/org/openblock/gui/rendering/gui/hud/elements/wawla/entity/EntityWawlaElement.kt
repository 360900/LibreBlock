/*
 * OpenBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.gui.rendering.gui.hud.elements.wawla.entity

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.math.simple.DoubleMath.rounded10
import org.openblock.camera.target.targets.EntityTarget
import org.openblock.data.container.equipment.EquipmentSlots
import org.openblock.data.entities.entities.LivingEntity
import org.openblock.data.entities.wawla.EntityWawlaProvider
import org.openblock.data.registries.effects.attributes.MinecraftAttributes
import org.openblock.data.registries.identified.Namespaces
import org.openblock.data.text.BaseComponent
import org.openblock.data.text.ChatComponent
import org.openblock.data.text.ChatComponentUtil.removeTrailingNewlines
import org.openblock.data.text.TextComponent
import org.openblock.data.text.formatting.color.ChatColors
import org.openblock.gui.rendering.gui.elements.Element
import org.openblock.gui.rendering.gui.elements.text.TextElement
import org.openblock.gui.rendering.gui.hud.elements.wawla.WawlaElement
import org.openblock.gui.rendering.gui.hud.elements.wawla.WawlaHUDElement

class EntityWawlaElement(wawla: WawlaHUDElement, private val target: EntityTarget) : WawlaElement(wawla) {
    override val elements: List<Element?> = listOf(
        createName(),
        createBaseInformation(),
        createAdditionalInformation(),
        createIdentifierElement(target.entity.type),
        createMod(),
    )

    init {
        forceSilentApply()
    }


    private fun createName(): TextElement {
        return createNameElement(target.entity.name, target.entity.type.translationKey, ChatComponent.of(target.entity.type.identifier))
    }

    private fun createMod(): TextElement? {
        val namespace = target.entity.type.identifier.namespace
        if (namespace == Namespaces.DEFAULT) {
            return null
        }
        return TextElement(guiRenderer, TextComponent(namespace).color(ChatColors.BLUE), background = null)
    }

    private fun createBaseInformation(): TextElement? {
        val entity = target.entity
        val component = BaseComponent()
        if (entity is LivingEntity && wawla.profile.entity.health) {
            component += TextComponent("Health: ${entity.health.rounded10}/${java.lang.Float.max(0.0f, entity.attributes[MinecraftAttributes.MAX_HEALTH].toFloat() + entity.absorptionHearts)}")
            component += "\n"
        }
        val hand = entity.nullCast<LivingEntity>()?.equipment?.get(EquipmentSlots.MAIN_HAND)
        if (wawla.profile.entity.hand && hand != null) {
            component += TextComponent("Hand: ${hand.count}x ${hand.item}")
            component += "\n"
        }

        component.removeTrailingNewlines()
        if (component.length == 0) return null

        component.setFallbackColor(ChatColors.GRAY)

        return TextElement(guiRenderer, component, background = null)
    }

    private fun createAdditionalInformation(): TextElement? {
        if (target.entity !is EntityWawlaProvider) return null

        val text = target.entity.getWawlaInformation(context.session, target)

        if (text is BaseComponent) text.removeTrailingNewlines()
        if (text.length == 0) return null // isEmpty

        text.setFallbackColor(ChatColors.GRAY)

        return TextElement(guiRenderer, text, background = null)
    }
}
