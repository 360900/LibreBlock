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

package org.libreblock.gui.rendering.gui.hud

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.hud.elements.hotbar.NowPlayingElement

/** What a transfer keeps for the elements of the next session: the action bar with its running timer, the chat draft and the perspective. */
class HudCarry(context: RenderContext, hud: HUDManager) {
    private val actionBar = hud[NowPlayingElement]?.layout?.keep()
    private val draft = hud[ChatElement]?.layout?.keptDraft
    private val perspective = context.cameraOrNull?.view?.perspective ?: 0

    fun restore(context: RenderContext, hud: HUDManager) {
        actionBar?.let { hud[NowPlayingElement]?.layout?.restore(it) }
        hud[ChatElement]?.layout?.keptDraft = draft
        if (perspective != 0) context.cameraOrNull?.view?.perspective = perspective
    }
}
