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

package org.libreblock.singleplayer

import org.libreblock.client.Client
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement

/** The low disk notice, from the client's own check of a hosted world or from the server's packet. */
object HostNotices {

    /** A system toast, shown at the next task run of the main thread. */
    fun lowDiskSpace() {
        val context = Client.active?.context ?: return
        context.queue += {
            context.renderer[GUIRenderer]?.systemToast(
                ScreenText.tr(context, "chunk.toast.lowDiskSpace"),
                ScreenText.tr(context, "chunk.toast.lowDiskSpace.description"),
                ToastsElement.Kinds.LOW_DISK_SPACE,
                long = true,
            )
        }
    }
}
