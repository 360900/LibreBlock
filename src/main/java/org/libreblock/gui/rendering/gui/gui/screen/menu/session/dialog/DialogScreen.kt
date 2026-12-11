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

package org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.dialog.AfterAction
import org.libreblock.data.dialog.Dialog
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogInput
import org.libreblock.data.dialog.DialogTemplate
import org.libreblock.data.dialog.DialogValue
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.network.session.play.PlaySession

class DialogScreen(
    guiRenderer: GUIRenderer,
    val session: PlaySession,
    val dialog: Dialog,
) : Menu(guiRenderer, preferredElementWidth = dialog.buttonWidth.toFloat() * minOf(dialog.columns, 2)) {
    private val values: MutableList<Pair<String, () -> DialogValue>> = mutableListOf()
    private val warning = ButtonElement(guiRenderer, "!") { DialogWarningScreen.open(guiRenderer, session) }.apply { size = Vec2f(WARNING_SIZE, WARNING_SIZE); parent = this@DialogScreen }

    init {
        canPop = false
        this += TextElement(guiRenderer, dialog.title, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f))
        for (body in dialog.body) {
            this += TextElement(guiRenderer, body, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        }
        if (dialog.body.isNotEmpty() || dialog.inputs.isNotEmpty()) this += SpacerElement(guiRenderer, Vec2f(0.0f, 5.0f))
        for (input in dialog.inputs) {
            addInput(input)
        }
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        val buttons: MutableList<Element> = mutableListOf()
        for (link in if (dialog.serverLinks) session.serverLinks else emptyList()) {
            buttons += ButtonElement(guiRenderer, link.name(session.language)) { DialogActions.run(this, DialogAction.OpenURL(link.uri), dialog.afterAction) }
        }
        for (choice in dialog.choices) {
            buttons += ButtonElement(guiRenderer, choice.externalTitle) { DialogActions.run(this, DialogAction.ShowDialog(choice), dialog.afterAction) }
        }
        val exit = if (dialog.type.toString() == "minecraft:notice" || dialog.type.toString() == "minecraft:confirmation") null else dialog.cancel
        for (button in dialog.buttons) {
            if (button === exit) continue
            buttons += ButtonElement(guiRenderer, button.label) { DialogActions.run(this, button.action, dialog.afterAction) }
        }
        for (row in buttons.chunked(dialog.columns)) {
            add(*row.toTypedArray())
        }
        if (exit != null) {
            this += ButtonElement(guiRenderer, exit.label) { DialogActions.run(this, exit.action, dialog.afterAction) }
        }
    }

    private fun addInput(input: DialogInput) {
        when (input) {
            is DialogInput.Toggle -> {
                val element = SwitchElement(guiRenderer, input.label, input.initial, parent = null) {}
                this += element
                values += input.key to { input.value(element.state) }
            }

            is DialogInput.Text -> {
                if (input.labelVisible) this += TextElement(guiRenderer, input.label, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
                val tooltip = TextElement(guiRenderer, ChatComponent.EMPTY, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
                lateinit var box: TextBoxElement
                box = TextBoxElement(guiRenderer, input.initial, maxLength = input.maxLength, onChangeCallback = {
                    if (DialogInput.Text.looksLikeEmail(box.value)) tooltip.text = TextComponent(IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.custom_screen_info.input.tooltip")).message).color(ChatColors.RED)
                })
                input.multiline?.let { box.size = Vec2f(box.size.x, it.computedHeight.toFloat()) }
                this += box
                this += tooltip
                values += input.key to { input.value(box.value) }
            }

            is DialogInput.SingleOption -> {
                var index = input.initialIndex
                fun label(): ChatComponent {
                    val option = input.options[index]
                    val display = option.display ?: ChatComponent.of(option.id)
                    if (!input.labelVisible) return display
                    return BaseComponent(input.label, ": ", display)
                }
                lateinit var button: ButtonElement
                button = ButtonElement(guiRenderer, label()) {
                    index = (index + 1) % input.options.size
                    button.textElement.text = label()
                }
                this += button
                values += input.key to { input.value(index) }
            }

            is DialogInput.NumberRange -> {
                val format = ResourceLocation.of(input.labelFormat)
                val slider = SliderElement(guiRenderer, input.label.message, 0.0f, 1.0f, input.initialSlider, format = { session.language.forceTranslate(format, input.label, DialogInput.NumberRange.format(input.scaled(it))).message }) {}
                this += slider
                values += input.key to { input.value(slider.value) }
            }
        }
    }

    private fun values() = values.map { (key, value) -> key to value() }

    fun tags() = DialogTemplate.tags(values())

    fun templates() = DialogTemplate.templates(values())

    fun cancel() {
        if (!dialog.canCloseWithEscape) return
        DialogActions.run(this, dialog.cancel?.action, AfterAction.CLOSE)
    }

    private val warningPosition: Vec2f
        get() = Vec2f(maxOf(0.0f, size.x - 2 * WARNING_SIZE), minOf(5.0f, size.y))

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        warning.render(offset + warningPosition, consumer, options)
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val delta = position - warningPosition
        if (delta.x >= 0.0f && delta.y >= 0.0f && delta.x < WARNING_SIZE && delta.y < WARNING_SIZE) return Pair(warning, delta)
        return super.getAt(position)
    }

    companion object {
        const val WARNING_SIZE = 20.0f
    }
}
