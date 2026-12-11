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
package org.libreblock.data.dialog

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent

sealed interface DialogAction {
    data class ChangePage(val page: Int) : DialogAction
    data class CopyToClipboard(val value: String) : DialogAction
    data class Custom(val id: ResourceLocation, val payload: Any?) : DialogAction
    data class DynamicCustom(val id: ResourceLocation, val additions: Map<*, *>?) : DialogAction
    data class DynamicRunCommand(val template: String) : DialogAction
    data class OpenURL(val url: java.net.URI) : DialogAction
    data class RunCommand(val command: String) : DialogAction
    data class ShowDialog(val dialog: Dialog) : DialogAction
    data class SuggestCommand(val command: String) : DialogAction
}

data class DialogButton(
    val label: ChatComponent,
    val action: DialogAction?,
    val tooltip: ChatComponent?,
    val width: Int,
)

enum class AfterAction {
    CLOSE,
    NONE,
    WAIT_FOR_RESPONSE,
    ;
}

data class Dialog(
    val type: ResourceLocation,
    val title: ChatComponent,
    val externalTitle: ChatComponent,
    val body: List<ChatComponent>,
    val buttons: List<DialogButton>,
    val choices: List<Dialog>,
    val canCloseWithEscape: Boolean,
    val columns: Int,
    val pause: Boolean = true,
    val afterAction: AfterAction = AfterAction.CLOSE,
    val inputs: List<DialogInput> = emptyList(),
    val cancel: DialogButton? = null,
    val buttonWidth: Int = 150,
) {
    val serverLinks get() = type.toString() == "minecraft:server_links"
}
