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
import org.libreblock.config.profile.profiles.gui.hud.wawla.WawlaC
import org.libreblock.data.registries.blocks.wawla.BlockWawlaProvider
import org.libreblock.data.text.BaseComponent
import org.libreblock.gui.rendering.gui.hud.elements.wawla.WawlaRow
import org.libreblock.protocol.network.session.play.PlaySession

object BlockWawlaRows {

    fun of(session: PlaySession, profile: WawlaC, target: BlockTarget): List<WawlaRow> {
        val block = target.state.block
        return listOfNotNull(
            WawlaRow.name(session, null, block.translationKey, block),
            WawlaRow.information(information(session, target)),
            if (profile.identifier) WawlaRow.identifier(block) else null,
            WawlaRow.mod(block),
        )
    }

    private fun information(session: PlaySession, target: BlockTarget): BaseComponent {
        val component = BaseComponent()

        if (target.state.block is BlockWawlaProvider) {
            component += target.state.block.getWawlaInformation(session, target)
            component += "\n"
        }
        if (target.entity is BlockWawlaProvider) {
            component += target.entity.getWawlaInformation(session, target)
            component += "\n"
        }
        return component
    }
}
