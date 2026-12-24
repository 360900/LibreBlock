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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.i.Vec3i
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.block.JigsawBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.test.TestBlockBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.StructureBlockModes
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.protocol.packets.c2s.play.block.GenerateStructureC2SP
import org.libreblock.protocol.packets.c2s.play.block.JigsawBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.SetTestBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.StructureBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.TestInstanceBlockActionC2SP

private val FIELD = AbstractCommandScreen.PROPERTIES
private val STATUS_TEXT = TextRenderProperties(shadow = true, charSpacing = EditScreen.COMPACT_SPACING)

/** A single-line field narrated by [name]. */
private fun EditScreen.field(value: String, maxLength: Int, name: String, onChange: () -> Unit = {}) = EditTextInput(guiRenderer, value, maxLength, FIELD, onChange = onChange, narration = name, scrolls = true)

private val AXES = listOf("x", "y", "z")

private fun EditScreen.onOff(value: Boolean) = translate(if (value) "options.on" else "options.off")

private fun EditScreen.label(key: String, x: Int, y: Int, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) =
    drawText(translate(key), x, y, EditScreenSpec.LABEL_COLOR, consumer, options, offset, shadow = true)

/** Jigsaw block editor (statements 30 and 31). */
class JigsawScreen(guiRenderer: GUIRenderer, val entity: JigsawBlockEntity) : EditScreen(guiRenderer) {
    override val narratesOnResize get() = true
    private val pool = field(entity.pool, 128, "jigsaw_block.pool") { update() }
    private val name = field(entity.name, 128, "jigsaw_block.name") { update() }
    private val target = field(entity.target, 128, "jigsaw_block.target") { update() }
    private val finalState = field(entity.finalState, 256, "jigsaw_block.final_state")
    private val selection = field(entity.selectionPriority.toString(), 3, "jigsaw_block.selection_priority")
    private val placement = field(entity.placementPriority.toString(), 3, "jigsaw_block.placement_priority")
    private val vertical = entity.state.getOrNull(BlockProperties.ORIENTATION)?.let { JigsawBlockEntity.verticalFront(it) } ?: false
    private var joint = entity.joint
    private var levels = 0
    private var keep = true
    private lateinit var doneButton: ButtonElement
    private lateinit var generate: ButtonElement
    private lateinit var slider: SliderElement
    private var jointButton: EditCycleButton<String>? = null

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        val poolBox = add(pool, EditScreenSpec.jigsawField(width, 20), bordered = true)
        add(name, EditScreenSpec.jigsawField(width, 55), bordered = true)
        add(target, EditScreenSpec.jigsawField(width, 90), bordered = true)
        add(finalState, EditScreenSpec.jigsawField(width, 125), bordered = true)
        add(selection, EditScreenSpec.jigsawSelectionPriority(width), bordered = true, tooltip = translate("jigsaw_block.selection_priority.tooltip"))
        add(placement, EditScreenSpec.jigsawPlacementPriority(width), bordered = true, tooltip = translate("jigsaw_block.placement_priority.tooltip"))
        jointButton = if (vertical) cycle(EditScreenSpec.jigsawJoint(width), "jigsaw_block.joint_label", JOINTS, joint, display = { translate("jigsaw_block.joint.$it") }) { joint = it; update() }.second else null
        // the label shows the kept levels, so after a resize it agrees with Generate until the handle moves
        slider = SliderElement(guiRenderer, "", 0.0, 1.0, 0.0, { translate("jigsaw_block.levels", levels) }) { levels = EditScreenSpec.jigsawLevels(it); update() }
        add(slider, EditScreenSpec.jigsawLevelsSlider(width))
        cycle(EditScreenSpec.jigsawKeep(width), "jigsaw_block.keep_jigsaws", BOOLEANS, keep, nameAndValue = true, display = { onOff(it) }) { keep = it; update() }
        generate = button(translate("jigsaw_block.generate"), EditScreenSpec.jigsawGenerate(width)) { generate() }.element as ButtonElement
        doneButton = button(translate("gui.done"), EditScreenSpec.technicalDone(width)) { done() }.element as ButtonElement
        button(translate("gui.cancel"), EditScreenSpec.technicalCancel(width)) { close() }
        focusField(poolBox)
        update()
    }

    private fun update() {
        if (!::doneButton.isInitialized) return
        val valid = EditScreenSpec.validIdentifier(pool.value) && EditScreenSpec.validIdentifier(name.value) && EditScreenSpec.validIdentifier(target.value)
        doneButton.disabled = !valid
        generate.disabled = !valid
        cacheUpToDate = false
    }

    private fun done() {
        val parsedPool = EditScreenSpec.parseIdentifier(pool.value)?.toString() ?: return
        val parsedName = EditScreenSpec.parseIdentifier(name.value)?.toString() ?: return
        val parsedTarget = EditScreenSpec.parseIdentifier(target.value)?.toString() ?: return
        session.connection.send(JigsawBlockC2SP(
            position = entity.position, targetPool = parsedPool, finalState = finalState.value, attachmentType = "", name = parsedName, target = parsedTarget,
            jointType = joint, selectionPriority = EditScreenSpec.parseInt(selection.value), placementPriority = EditScreenSpec.parseInt(placement.value),
        ))
        close()
    }

    private fun generate() {
        done()
        session.connection.send(GenerateStructureC2SP(entity.position, levels, keep))
    }

    override fun keyAfter(key: KeyCodes): Boolean {
        if ((key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_KP_ENTER) || doneButton.disabled) return false
        done()
        return true
    }

    override fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val x = width / 2 - 153
        label("jigsaw_block.pool", x, 10, offset, consumer, options)
        label("jigsaw_block.name", x, 45, offset, consumer, options)
        label("jigsaw_block.target", x, 80, offset, consumer, options)
        label("jigsaw_block.final_state", x, 115, offset, consumer, options)
        label("jigsaw_block.selection_priority", x, 150, offset, consumer, options)
        label("jigsaw_block.placement_priority", width / 2 - 50, 150, offset, consumer, options)
        if (vertical) label("jigsaw_block.joint_label", width / 2 + 53, 150, offset, consumer, options)
    }

    private companion object {
        val JOINTS = listOf("rollable", "aligned")
    }
}

/** Structure block editor (statements 32 and 33). */
class StructureBlockScreen(guiRenderer: GUIRenderer, val entity: StructureBlockEntity) : EditScreen(guiRenderer) {
    override val narratesOnResize get() = true
    override fun narration() = translate("block.minecraft.structure_block").plain
    private val name = EditTextInput(guiRenderer, entity.name, 128, FIELD, typed = EditScreenSpec::structureNameChar, narration = "structure_block.structure_name", scrolls = true)
    private val position = arrayOf(entity.posX, entity.posY, entity.posZ).zip(AXES).map { (value, axis) -> field(value.toString(), 15, "structure_block.position.$axis") }
    private val sizes = arrayOf(entity.sizeX, entity.sizeY, entity.sizeZ).zip(AXES).map { (value, axis) -> field(value.toString(), 15, "structure_block.size.$axis") }
    private val integrity = field(EditScreenSpec.formatIntegrity(entity.integrity), 15, "structure_block.integrity.integrity")
    private val seed = field(entity.seed.toString(), 31, "structure_block.integrity.seed")
    private val data = field(entity.metadata, 128, "structure_block.custom_data")
    private var submitted = false
    private val modeWidgets: MutableMap<Widget, Set<StructureBlockModes>> = mutableMapOf()
    private lateinit var mode: EditCycleButton<StructureBlockModes>
    private lateinit var mirror: EditCycleButton<StructureBlockEntity.Mirror>
    private val rotations: MutableList<ButtonElement> = mutableListOf()
    private val toggles: MutableList<Pair<EditCycleButton<Boolean>, () -> Boolean>> = mutableListOf()
    private lateinit var nameBox: Widget

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        modeWidgets.clear()
        rotations.clear()
        toggles.clear()
        entity.capture()
        val center = width / 2
        button(translate("gui.done"), EditScreenSpec.technicalDone(width)) { send(StructureBlockC2SP.StructureBlockActions.UPDATE) }
        button(translate("gui.cancel"), EditScreenSpec.technicalCancel(width)) { close() }
        button(translate("structure_block.button.save"), Rect(center + 104, 185, 50, 20)) { send(StructureBlockC2SP.StructureBlockActions.SAVE) }.modes(SAVE)
        button(translate("structure_block.button.load"), Rect(center + 104, 185, 50, 20)) { send(StructureBlockC2SP.StructureBlockActions.LOAD) }.modes(LOAD)
        mode = cycle(EditScreenSpec.technicalModeButton(width), null, MODES, entity.mode, MODES + DATA, display = { translate("structure_block.mode.${it.name.lowercase()}") }) { entity.changeMode(it); update() }.second
        button(translate("structure_block.button.detect_size"), Rect(center + 104, 120, 50, 20)) { send(StructureBlockC2SP.StructureBlockActions.DETECT_SIZE) }.modes(SAVE)
        toggle(Rect(center + 104, 160, 50, 20), "structure_block.include_entities", { !entity.ignoreEntities }) { entity.ignoreEntities = !it }.modes(SAVE, LOAD)
        toggle(Rect(center + 104, 120, 50, 20), "structure_block.strict", { entity.strict }) { entity.strict = it }.modes(LOAD)
        val (mirrorWidget, mirror) = cycle(Rect(center - 20, 185, 40, 20), null, StructureBlockEntity.Mirror.entries, entity.mirror, display = { translate("mirror.${it.name.lowercase()}") }) { entity.mirror = it; update() }
        mirrorWidget.modes(LOAD)
        this.mirror = mirror
        toggle(Rect(center + 104, 80, 50, 20), "structure_block.show_air", { entity.showAir }) { entity.showAir = it }.modes(SAVE)
        toggle(Rect(center + 104, 80, 50, 20), "structure_block.show_boundingbox", { entity.showBoundingBox }) { entity.showBoundingBox = it }.modes(LOAD)
        for ((index, label) in ROTATIONS.withIndex()) {
            val widget = button(label, Rect(EditScreenSpec.structureRotationX(width, index), 185, 40, 20)) { entity.rotation = StructureBlockEntity.Rotation.entries[index]; update() }.modes(LOAD)
            rotations += widget.element as ButtonElement
        }
        nameBox = add(name, Rect(center - 152, 40, 300, 20), bordered = true).modes(SAVE, LOAD, CORNER)
        for (index in 0 until 3) add(position[index], Rect(EditScreenSpec.structureColumnX(width, index), 80, 80, 20), bordered = true).modes(SAVE, LOAD)
        for (index in 0 until 3) add(sizes[index], Rect(EditScreenSpec.structureColumnX(width, index), 120, 80, 20), bordered = true).modes(SAVE)
        add(integrity, Rect(center - 152, 120, 80, 20), bordered = true).modes(LOAD)
        add(seed, Rect(center - 72, 120, 80, 20), bordered = true).modes(LOAD)
        add(data, Rect(center - 152, 120, 240, 20), bordered = true).modes(DATA)
        update()
        if (nameBox.visible) focusField(nameBox)
    }

    private fun Widget.modes(vararg modes: StructureBlockModes): Widget {
        modeWidgets[this] = modes.toSet()
        return this
    }

    private fun toggle(rect: Rect, name: String, value: () -> Boolean, set: (Boolean) -> Unit): Widget {
        val (widget, button) = cycle(rect, name, BOOLEANS, value(), display = { onOff(it) }) { set(it); update() }
        toggles += Pair(button, value)
        return widget
    }

    private fun update() {
        for ((widget, modes) in modeWidgets) widget.visible = entity.mode in modes
        if (focused?.visible == false) focus(null)
        mode.select(entity.mode)
        mirror.select(entity.mirror)
        for ((index, button) in rotations.withIndex()) button.disabled = entity.rotation.ordinal == index
        for ((button, value) in toggles) button.select(value())
        cacheUpToDate = false
    }

    private fun send(action: StructureBlockC2SP.StructureBlockActions) {
        submitted = true
        session.connection.send(StructureBlockC2SP(
            entity.position, action, StructureBlockC2SP.StructureBlockModes.entries[entity.mode.ordinal], name.value,
            EditScreenSpec.wireByte(position[0].value), EditScreenSpec.wireByte(position[1].value), EditScreenSpec.wireByte(position[2].value),
            EditScreenSpec.wireByte(sizes[0].value), EditScreenSpec.wireByte(sizes[1].value), EditScreenSpec.wireByte(sizes[2].value),
            StructureBlockC2SP.StructureBlockMirrors.entries[entity.mirror.ordinal], StructureBlockC2SP.StructureBlockRotations.entries[entity.rotation.ordinal],
            data.value, EditScreenSpec.parseIntegrity(integrity.value), EditScreenSpec.parseSeed(seed.value),
            EditScreenSpec.structureFlags(entity.ignoreEntities, entity.showAir, entity.showBoundingBox, entity.strict).toByte(),
        ))
        close()
    }

    override fun keyAfter(key: KeyCodes): Boolean {
        if (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_KP_ENTER) return false
        send(StructureBlockC2SP.StructureBlockActions.UPDATE)
        return true
    }

    override fun onClose() {
        super.onClose()
        if (!submitted) entity.restore()
    }

    override fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val center = width / 2
        drawCentered(translate("block.minecraft.structure_block"), center, 10, EditScreenSpec.TITLE_COLOR, consumer, options, offset)
        val mode = entity.mode
        if (mode != DATA) label("structure_block.structure_name", center - 153, 30, offset, consumer, options)
        if (mode == SAVE || mode == LOAD) {
            label("structure_block.position", center - 153, 70, offset, consumer, options)
            right(if (mode == SAVE) "structure_block.show_air" else "structure_block.show_boundingbox", 70, offset, consumer, options)
            right("structure_block.include_entities", 150, offset, consumer, options)
        }
        when (mode) {
            SAVE -> {
                label("structure_block.size", center - 153, 110, offset, consumer, options)
                right("structure_block.detect_size", 110, offset, consumer, options)
            }

            LOAD -> {
                label("structure_block.integrity", center - 153, 110, offset, consumer, options)
                right("structure_block.strict", 110, offset, consumer, options)
            }

            DATA -> label("structure_block.custom_data", center - 153, 110, offset, consumer, options)
            else -> Unit
        }
        drawText(translate("structure_block.mode_info.${mode.name.lowercase()}"), center - 153, 174, EditScreenSpec.LABEL_COLOR, consumer, options, offset, shadow = true)
    }

    private fun right(key: String, y: Int, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val text = translate(key)
        drawText(text, width / 2 + 154 - textWidth(text), y, EditScreenSpec.LABEL_COLOR, consumer, options, offset, shadow = true)
    }

    private companion object {
        val SAVE = StructureBlockModes.SAVE
        val LOAD = StructureBlockModes.LOAD
        val CORNER = StructureBlockModes.CORNER
        val DATA = StructureBlockModes.DATA
        val MODES = listOf(SAVE, LOAD, CORNER)
        val ROTATIONS = listOf("0", "90", "180", "270")
    }
}

/** Test block editor (statement 34). */
class TestBlockScreen(guiRenderer: GUIRenderer, val entity: TestBlockBlockEntity) : EditScreen(guiRenderer) {
    override fun narration() = translate("block.minecraft.test_block").plain
    private val initialMessage = entity.message
    private var mode = entity.mode
    private val message = field(initialMessage, 128, "test_block.message")
    private lateinit var messageBox: Widget
    private lateinit var modeButton: EditCycleButton<TestBlockBlockEntity.Mode>

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        message.replace(initialMessage)
        messageBox = add(message, Rect(width / 2 - 152, 80, 240, 20), bordered = true)
        modeButton = cycle(EditScreenSpec.technicalModeButton(width), null, TestBlockBlockEntity.Mode.entries, mode, display = { translate("test_block.mode.${it.name.lowercase()}") }) { mode = it; update() }.second
        button(translate("gui.done"), EditScreenSpec.technicalDone(width)) {
            session.connection.send(SetTestBlockC2SP(entity.position, mode.ordinal, message.value))
            close()
        }
        button(translate("gui.cancel"), EditScreenSpec.technicalCancel(width)) { close() }
        update()
        if (messageBox.visible) focusField(messageBox)
    }

    private fun update() {
        messageBox.visible = mode != TestBlockBlockEntity.Mode.START
        if (focused?.visible == false) focus(null)
        modeButton.select(mode)
        cacheUpToDate = false
    }

    override fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        drawCentered(translate("block.minecraft.test_block"), width / 2, 10, EditScreenSpec.TITLE_COLOR, consumer, options, offset)
        if (messageBox.visible) label("test_block.message", width / 2 - 153, 70, offset, consumer, options)
        drawText(translate("test_block.mode_info.${mode.name.lowercase()}"), width / 2 - 153, 174, EditScreenSpec.LABEL_COLOR, consumer, options, offset, shadow = true)
    }
}

/** Test instance block editor (statements 35 and 36). */
class TestInstanceScreen(guiRenderer: GUIRenderer, val entity: TestInstanceBlockBlockEntity) : EditScreen(guiRenderer) {
    override fun narration() = translate("block.minecraft.test_instance_block").plain
    private lateinit var id: EditTextInput
    private lateinit var sizes: List<EditTextInput>
    private lateinit var rotation: EditCycleButton<Int>
    private lateinit var entities: EditCycleButton<Boolean>
    private lateinit var save: ButtonElement
    private var export: ButtonElement? = null
    private var rotationValue = 0
    private var include = true
    private var status: ChatComponent = ChatComponent.EMPTY
        set(value) {
            field = value
            statusLines = wrapStatus(value)
            statusArea.contentHeight = EditScreenSpec.LINE_HEIGHT * statusLines.size + 8
            statusArea.amount = 0.0
            cacheUpToDate = false
        }
    private var statusLines: List<ChatComponent> = emptyList()
    private val statusArea = ScrollArea(0, STATUS_TOP, EditScreenSpec.TEST_WIDTH, STATUS_HEIGHT, step = EditScreenSpec.LINE_HEIGHT.toDouble())
    private var statusPanel: Widget? = null
    private var statusHovered = false
        set(value) {
            if (field == value) return
            field = value
            cacheUpToDate = false
        }

    /** Hovered in mouse mode, focused in a keyboard mode, never with no input type. */
    private val statusHighlighted: Boolean
        get() {
            val type = guiRenderer.widgetInput.inputType
            return if (type.isKeyboard) focused != null && focused === statusPanel else type == InputType.MOUSE && statusHovered
        }
    private var drawnHighlighted = false
    private var pendingSize: Vec3i? = null

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        val left = EditScreenSpec.testLeft(width)
        id = field(entity.test ?: "", 128, "test_instance_block.test_id") { query() }
        sizes = entity.size.map { field(it.toString(), 15, "test_instance_block.size") }
        pendingSize?.let {
            pendingSize = null
            for ((index, value) in intArrayOf(it.x, it.y, it.z).withIndex()) sizes[index].replace(value.toString())
        }
        rotationValue = entity.effectiveRotation.ordinal
        include = !entity.ignoreEntities
        val idBox = add(id, Rect(left, 40, EditScreenSpec.TEST_WIDTH, 20), bordered = true)
        status = ChatComponent.EMPTY
        statusArea.release()
        statusArea.x = left
        statusArea.barX = left + EditScreenSpec.TEST_WIDTH
        statusPanel = add(StatusPanel(), Rect(left, STATUS_TOP, EditScreenSpec.TEST_WIDTH + ScrollArea.BAR_WIDTH, STATUS_HEIGHT))
        fun row(count: Int, index: Int, y: Int) = Rect(EditScreenSpec.testRowX(width, count, index), y, EditScreenSpec.testRowWidth(count), 20)
        for ((index, size) in sizes.withIndex()) add(size, row(5, index, 160), bordered = true)
        rotation = cycle(row(5, 3, 160), "test_instance_block.rotation", ROTATIONS.indices.toList(), rotationValue, display = { TextComponent(ROTATIONS[it]) }) { rotationValue = it; update() }.second
        entities = cycle(row(5, 4, 160), "test_instance_block.entities", BOOLEANS, include, display = { onOff(it) }) { include = it; update() }.second
        val count = if (DEVELOPMENT) 3 else 2
        button(translate("test_instance.action.reset"), row(count, 0, 185)) { action(RESET, true) }
        save = button(translate("test_instance.action.save"), row(count, 1, 185)) { action(SAVE, true) }.element as ButtonElement
        export = if (DEVELOPMENT) button("Export Structure", row(count, 2, 185)) { action(EXPORT, true) }.element as ButtonElement else null
        button(translate("test_instance.action.run"), row(3, 0, 210)) { action(RUN, true) }
        button(translate("gui.done"), row(3, 1, 210)) { action(SET, true) }
        button(translate("gui.cancel"), row(3, 2, 210)) { close() }
        if (lastInputKeyboard) focus(idBox)
        request(INIT)
    }

    private fun test(): ResourceLocation? = EditScreenSpec.parseIdentifier(id.value)

    private fun update() {
        val valid = test() != null
        save.disabled = rotationValue != 0 || !valid
        export?.disabled = save.disabled
        rotation.select(rotationValue)
        entities.select(include)
        cacheUpToDate = false
    }

    private fun query() {
        if (!::save.isInitialized) return
        request(QUERY)
    }

    /** Asks the server for the status of the test id; one that does not parse is reported right away. */
    private fun request(action: Int) {
        update()
        if (test() == null) status = TextComponent(translate("test_instance.description.invalid_id").message).color(ChatColors.RED)
        action(action, false)
    }

    private fun action(action: Int, close: Boolean) {
        val size = sizes.map { EditScreenSpec.parseTestSize(it.value) }
        session.connection.send(TestInstanceBlockActionC2SP(entity.position, action, test(), size[0], size[1], size[2], rotationValue, !include, 0, null))
        if (close) close()
    }

    fun status(status: ChatComponent, size: Vec3i?) {
        val error = entity.errorMessage
        this.status = if (error == null) status else BaseComponent(mutableListOf<ChatComponent>(translate("test_instance.description.failed", TextComponent(error.message).color(ChatColors.RED)), TextComponent("\n\n"), status))
        if (size != null) {
            if (::sizes.isInitialized) {
                for ((index, value) in intArrayOf(size.x, size.y, size.z).withIndex()) sizes[index].replace(value.toString())
            } else {
                pendingSize = size
            }
        }
        cacheUpToDate = false
    }

    override fun tick() {
        if (statusHighlighted != drawnHighlighted) cacheUpToDate = false
        super.tick()
    }

    private fun wrapStatus(status: ChatComponent): List<ChatComponent> {
        val element = TextElement(guiRenderer, status, background = null, properties = STATUS_TEXT)
        element.ignoreDisplaySize = true
        element.prefMaxSize = Vec2f((EditScreenSpec.TEST_WIDTH - 8).toFloat(), 100000.0f)
        return element.info.lines.map { it.text }
    }

    override fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val left = EditScreenSpec.testLeft(width)
        drawCentered(translate("block.minecraft.test_instance_block"), width / 2, 10, EditScreenSpec.TITLE_COLOR, consumer, options, offset)
        label("test_instance_block.test_id", left, 30, offset, consumer, options)
        val canvas = ScreenCanvas(guiRenderer, offset, consumer, options)
        drawnHighlighted = statusHighlighted
        canvas.sprite(if (drawnHighlighted) "widget/text_field_highlighted" else "widget/text_field", left, STATUS_TOP, EditScreenSpec.TEST_WIDTH, STATUS_HEIGHT)
        val scroll = statusArea.amount.toFloat()
        val clipped = consumer.scissor(offset.x + left + 1, offset.y + STATUS_TOP + 1, offset.x + left + EditScreenSpec.TEST_WIDTH - 1, offset.y + STATUS_TOP + STATUS_HEIGHT - 1)
        for ((i, line) in statusLines.withIndex()) {
            val top = 4 + i * EditScreenSpec.LINE_HEIGHT - scroll
            if (top + EditScreenSpec.LINE_HEIGHT > 1 && top < STATUS_HEIGHT - 1) drawText(line, left + 4, STATUS_TOP + 4 + i * EditScreenSpec.LINE_HEIGHT, -1, clipped, options, offset - Vec2f(0.0f, scroll), shadow = true)
        }
        if (statusArea.canScroll) {
            canvas.sprite("widget/scroller_background", left + EditScreenSpec.TEST_WIDTH, STATUS_TOP, ScrollArea.BAR_WIDTH, STATUS_HEIGHT)
            canvas.sprite("widget/scroller", left + EditScreenSpec.TEST_WIDTH, statusArea.handleTop, ScrollArea.BAR_WIDTH, statusArea.handleHeight)
        }
        label("test_instance_block.size", left, 150, offset, consumer, options)
        label("test_instance_block.rotation", EditScreenSpec.testRowX(width, 5, 3), 150, offset, consumer, options)
        label("test_instance_block.entities", EditScreenSpec.testRowX(width, 5, 4), 150, offset, consumer, options)
    }

    /**
     * The status panel as a focusable text area narrating its current text; the screen draws it.
     * Its mouse area includes the scroll bar column right of the box. It takes the wheel and drags the bar itself,
     * so focusing it on a click loses neither. Only the box itself counts as hovered.
     */
    private inner class StatusPanel : Element(guiRenderer), NarratableWidget, MouseCapturing {
        private var lastY = 0.0
        override val canFocus get() = true
        override val isCapturingMouse get() = statusArea.dragging
        override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.text(output, status.plain)

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            statusHovered = position.x < EditScreenSpec.TEST_WIDTH
            return true
        }

        override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
            statusHovered = position.x < EditScreenSpec.TEST_WIDTH
            return true
        }

        override fun onMouseLeave(): Boolean {
            statusHovered = false
            return true
        }

        private fun screenX(position: Vec2f) = statusArea.x + position.x.toDouble()
        private fun screenY(position: Vec2f) = STATUS_TOP + position.y.toDouble()

        override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
            if (!statusArea.wheel(scrollOffset.y.toDouble())) return false
            this@TestInstanceScreen.cacheUpToDate = false
            return true
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (action != MouseActions.PRESS || button != MouseButtons.LEFT) return false
            lastY = screenY(position)
            focus(statusPanel)
            return statusArea.press(screenX(position), lastY, WidgetKeys.MOUSE_LEFT)
        }

        override fun onMouseMoveOutside(position: Vec2f): Boolean {
            val y = screenY(position)
            val dy = y - lastY
            lastY = y
            if (guiRenderer.widgetInput.releaseMissed) statusArea.release()
            if (!guiRenderer.pointerDrags) return true
            if (!statusArea.drag(y, dy)) return false
            this@TestInstanceScreen.cacheUpToDate = false
            return true
        }

        override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
            if (action != MouseActions.RELEASE || button != MouseButtons.LEFT) return false
            statusArea.release()
            return true
        }
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit
        override fun forceSilentApply() = Unit
    }

    private companion object {
        const val INIT = 0
        const val QUERY = 1
        const val SET = 2
        const val RESET = 3
        const val SAVE = 4
        const val EXPORT = 5
        const val RUN = 6
        const val STATUS_TOP = 70
        const val STATUS_HEIGHT = 72
        const val DEVELOPMENT = false
        val ROTATIONS = listOf("0", "90", "180", "270")
    }
}
