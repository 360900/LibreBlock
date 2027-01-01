/*
 * LibreBlock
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

package org.libreblock.gui.rendering.gui.hud.elements.wawla.entity

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.math.simple.DoubleMath.rounded10
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.config.profile.profiles.gui.hud.wawla.WawlaC
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.wawla.EntityWawlaProvider
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.text.BaseComponent
import org.libreblock.gui.rendering.gui.hud.elements.wawla.WawlaRow
import org.libreblock.protocol.network.session.play.PlaySession

object EntityWawlaRows {

    fun of(session: PlaySession, profile: WawlaC, target: EntityTarget): List<WawlaRow> {
        val entity = target.entity
        return listOfNotNull(
            WawlaRow.name(session, entity.name, entity.type.translationKey, entity.type),
            WawlaRow.information(base(profile, target)),
            if (entity is EntityWawlaProvider) WawlaRow.information(entity.getWawlaInformation(session, target)) else null,
            if (profile.identifier) WawlaRow.identifier(entity.type) else null,
            WawlaRow.mod(entity.type),
        )
    }

    private fun base(profile: WawlaC, target: EntityTarget): BaseComponent {
        val entity = target.entity
        val component = BaseComponent()
        if (entity is LivingEntity && profile.entity.health) {
            val maxHealth = java.lang.Float.max(0.0f, entity.attributes[MinecraftAttributes.MAX_HEALTH].toFloat() + entity.absorptionHearts)
            component += IntegratedLanguage.ownText("wawla.health", entity.health.rounded10, maxHealth)
            component += "\n"
        }
        val hand = entity.nullCast<LivingEntity>()?.equipment?.get(EquipmentSlots.MAIN_HAND)
        if (profile.entity.hand && hand != null) {
            component += IntegratedLanguage.ownText("wawla.hand", hand.count, hand.item.toString())
            component += "\n"
        }
        return component
    }
}
