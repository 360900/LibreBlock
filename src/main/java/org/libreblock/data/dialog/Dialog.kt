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

enum class DialogAfterAction {
    CLOSE,
    NONE,
    WAIT_FOR_RESPONSE,
    ;
}

sealed interface DialogAction {
    data class ChangePage(val page: Int) : DialogAction
    data class CopyToClipboard(val value: String) : DialogAction
    data class Custom(val id: ResourceLocation, val payload: Any?) : DialogAction
    data class DynamicCustom(val id: ResourceLocation, val additions: Map<*, *>?) : DialogAction
    data class DynamicRunCommand(val template: DialogTemplate) : DialogAction
    data class OpenURL(val url: java.net.URI) : DialogAction
    data class RunCommand(val command: String) : DialogAction
    data class ShowDialog(val dialog: DialogHolder) : DialogAction
    data class SuggestCommand(val command: String) : DialogAction
}

sealed interface DialogHolder {
    data class Inline(val dialog: Dialog) : DialogHolder
    data class Reference(val id: ResourceLocation) : DialogHolder
}

sealed interface DialogSet {
    data class Tag(val id: ResourceLocation) : DialogSet
    data class Direct(val dialogs: List<DialogHolder>) : DialogSet
}

data class DialogButton(
    val label: ChatComponent,
    val action: DialogAction?,
    val tooltip: ChatComponent?,
    val width: Int,
)

sealed interface DialogBody {
    data class PlainMessage(val contents: ChatComponent, val width: Int) : DialogBody
    data class Item(
        val item: ResourceLocation,
        val count: Int,
        val components: Any?,
        val description: PlainMessage?,
        val showDecorations: Boolean,
        val showTooltip: Boolean,
        val width: Int,
        val height: Int,
    ) : DialogBody
}

data class DialogOption(val id: String, val display: ChatComponent?, val initial: Boolean)

sealed interface DialogInputControl {
    data class Text(val width: Int, val label: ChatComponent, val labelVisible: Boolean, val initial: String, val maxLength: Int, val multiline: Multiline?) : DialogInputControl {
        data class Multiline(val maxLines: Int?, val height: Int?)
    }

    data class Toggle(val label: ChatComponent, val initial: Boolean, val onTrue: String, val onFalse: String) : DialogInputControl
    data class SingleOption(val width: Int, val options: List<DialogOption>, val label: ChatComponent, val labelVisible: Boolean) : DialogInputControl
    data class NumberRange(val width: Int, val label: ChatComponent, val labelFormat: String, val start: Float, val end: Float, val initial: Float?, val step: Float?) : DialogInputControl
}

data class DialogInput(val key: String, val control: DialogInputControl)

sealed interface DialogType {
    /** [standard]: the dialog names no action and gets the OK button in the language of its reader. */
    data class Notice(val action: DialogButton, val standard: Boolean = false) : DialogType
    data class Confirmation(val yes: DialogButton, val no: DialogButton) : DialogType
    data class MultiAction(val actions: List<DialogButton>, val exit: DialogButton?, val columns: Int) : DialogType
    data class ServerLinks(val exit: DialogButton?, val columns: Int, val buttonWidth: Int) : DialogType
    data class DialogList(val dialogs: DialogSet, val exit: DialogButton?, val columns: Int, val buttonWidth: Int) : DialogType
}

data class Dialog(
    val type: DialogType,
    val title: ChatComponent,
    val externalTitle: ChatComponent?,
    val canCloseWithEscape: Boolean,
    val pause: Boolean,
    val afterAction: DialogAfterAction,
    val body: List<DialogBody>,
    val inputs: List<DialogInput>,
) {
    val buttonTitle: ChatComponent get() = externalTitle ?: title

    val cancelAction: DialogAction?
        get() = when (type) {
            is DialogType.Notice -> type.action.action
            is DialogType.Confirmation -> type.no.action
            is DialogType.MultiAction -> type.exit?.action
            is DialogType.ServerLinks -> type.exit?.action
            is DialogType.DialogList -> type.exit?.action
        }
}
