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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogCheckbox
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.TooltipButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldSummary
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Text helpers shared by the world list screens. */
abstract class WorldScreen(guiRenderer: GUIRenderer, background: Backgrounds = Backgrounds.MENU) : SpecScreen(guiRenderer, background) {
    fun lines(text: ChatComponent, width: Int): List<ChatComponent> = if (text.message.isEmpty()) emptyList() else TextLayout.split(text, width.toFloat(), context.font).map { it.text }

    fun centred(canvas: HudCanvas, text: ChatComponent, y: Int, color: Int = HudCanvas.WHITE) = canvas.text(text, ScreenSpec.centeredLeft(width / 2, canvas.width(text)), y, color, wrap = false)

    /** Centres [text] within the column starting at [origin] and [span] pixels wide. */
    fun centred(canvas: HudCanvas, text: ChatComponent, y: Int, origin: Int, span: Int, color: Int = HudCanvas.WHITE) = canvas.text(text, origin + (span - canvas.width(text)) / 2, y, color, wrap = false)

    /** A header title in a vertical stack at least [stack] wide. */
    fun stackTitle(canvas: HudCanvas, title: ChatComponent, y: Int, stack: Int = 0) = canvas.text(title, ScreenSpec.stackX(width, stack, canvas.width(title)), y, wrap = false)

    fun centredLines(canvas: HudCanvas, lines: List<ChatComponent>, y: Int, color: Int = HudCanvas.WHITE) {
        for ((index, line) in lines.withIndex()) centred(canvas, line, y + index * ScreenSpec.FONT_HEIGHT, color)
    }

    fun colored(text: ChatComponent, color: Int): ChatComponent = ScreenText.styled(text) { it.setFallbackColor(HudCanvas.argb(color)) }
}

/** The generic message screen (spec ui/screens statement 11); Escape does nothing. */
open class WorldMessageScreen(guiRenderer: GUIRenderer, val text: ChatComponent) : WorldScreen(guiRenderer), EscapeHandler {
    override val narrationTitle get() = text.plain
    override val narrateNavigation get() = false
    val box = add(MessageBox(guiRenderer, text))

    override fun layout(width: Int, height: Int) = move(box, width / 2 - box.size.x.toInt() / 2, height / 2 - 4)

    override fun onEscape() = Unit
    override val closesOnEscape get() = false

    class MessageBox(guiRenderer: GUIRenderer, private val text: ChatComponent) : Element(guiRenderer), NarratableWidget {
        private var focused = false
        override val canFocus get() = true

        init {
            forceSilentApply()
        }

        override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.text(output, text.plain)

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }

        override fun forceSilentApply() {
            _size = Vec2f(HudCanvas.width(guiRenderer, text) + 24, 33)
            cacheUpToDate = false
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            val width = size.x.toInt()
            val height = size.y.toInt()
            val outline = if (focused) HudCanvas.WHITE else OUTLINE
            canvas.fill(0, 0, width, height, outline)
            canvas.fill(1, 1, width - 1, height - 1, 0xFF000000.toInt())
            canvas.text(text, 12, 12)
        }

        private companion object {
            const val OUTLINE = 0xFFA0A0A0.toInt()
        }
    }
}

/** The alert screen (spec ui/world-list statement 53): Escape opens the title screen without running the button's action (statement 51). */
class WorldAlertScreen(guiRenderer: GUIRenderer, val title: ChatComponent, val message: ChatComponent, button: ChatComponent, private val titleColor: Int = HudCanvas.WHITE, private val toTitle: () -> Unit, action: () -> Unit) : WorldScreen(guiRenderer), EscapeHandler {
    override val narrationTitle get() = WidgetNarration.join(title.plain, message.plain)
    val button = button(button) { action() }

    override fun layout(width: Int, height: Int) {
        WorldListSpec.alertButton(width, height, lines(message, width - 50).size).let { move(button, it.x, it.y) }
    }

    override fun drawForeground(canvas: HudCanvas) {
        centred(canvas, title, WorldListSpec.ALERT_TITLE, titleColor)
        centredLines(canvas, lines(message, width - 50), WorldListSpec.ALERT_MESSAGE)
    }

    override fun onEscape() = toTitle()
}

/** The data pack failure screen (statement 59); Escape does nothing. */
class DataPackFailureScreen(guiRenderer: GUIRenderer, onSafeMode: () -> Unit, onBack: () -> Unit) : WorldScreen(guiRenderer), EscapeHandler {
    val message = tr("datapackFailure.title")
    override val narrationTitle get() = message.plain
    val safeMode = button(tr("datapackFailure.safeMode"), BUTTON) { onSafeMode() }
    val back = button(tr("gui.back"), BUTTON) { onBack() }

    override fun layout(width: Int, height: Int) {
        move(safeMode, width / 2 - 155, height / 6 + 96)
        move(back, width / 2 + 5, height / 6 + 96)
    }

    override fun drawForeground(canvas: HudCanvas) = centredLines(canvas, lines(message, width - 50), MESSAGE)

    override fun onEscape() = Unit
    override val closesOnEscape get() = false

    private companion object {
        const val BUTTON = 150
        const val MESSAGE = 70
    }
}

/** The error screen (statement 54): Cancel opens the title screen, Escape does nothing. */
class WorldErrorScreen(guiRenderer: GUIRenderer, val title: ChatComponent, val message: ChatComponent, onCancel: () -> Unit) : WorldScreen(guiRenderer, Backgrounds.NONE), EscapeHandler {
    override val narrationTitle get() = WidgetNarration.join(title.plain, message.plain)
    val cancel = button(tr("gui.cancel"), 200) { onCancel() }

    override fun layout(width: Int, height: Int) = WorldListSpec.Error.cancel(width).let { move(cancel, it.x, it.y) }

    override fun drawBackground(canvas: HudCanvas) = ScreenBackground.gradient(canvas, WorldListSpec.Error.TOP, WorldListSpec.Error.BOTTOM)

    override fun drawForeground(canvas: HudCanvas) {
        centred(canvas, title, WorldListSpec.Error.TITLE)
        centredLines(canvas, lines(message, width - 50), WorldListSpec.Error.MESSAGE)
    }

    override fun onEscape() = Unit
    override val closesOnEscape get() = false
}

/** The waiting screen (statement 52): loading dots, no button, Escape does nothing. */
class WorldWaitingScreen(guiRenderer: GUIRenderer, val title: ChatComponent, val message: ChatComponent) : WorldScreen(guiRenderer), EscapeHandler {
    override val narrationTitle get() = WidgetNarration.join(title.plain, message.plain)
    override val animated get() = true

    override fun layout(width: Int, height: Int) = Unit

    override fun drawForeground(canvas: HudCanvas) {
        centred(canvas, title, WorldListSpec.Waiting.TITLE)
        centred(canvas, TextComponent(WorldListSpec.frame(System.currentTimeMillis())), WorldListSpec.Waiting.DOTS, WorldListSpec.Waiting.DOTS_COLOR)
        centredLines(canvas, lines(message, WorldListSpec.Waiting.WRAP), WorldListSpec.Waiting.MESSAGE, WorldListSpec.GRAY)
    }

    override fun onEscape() = Unit
    override val closesOnEscape get() = false
}

/** The backup confirmation screen (statement 56); the proceed action gets whether to back up first and the checkbox state. */
class BackupConfirmScreen(
    guiRenderer: GUIRenderer,
    val title: ChatComponent,
    val message: ChatComponent,
    first: ChatComponent? = null,
    checkbox: Boolean = false,
    private val titleColor: Int = HudCanvas.WHITE,
    private val onCancel: () -> Unit,
    private val onProceed: (backup: Boolean, eraseCache: Boolean) -> Unit,
) : WorldScreen(guiRenderer), EscapeHandler {
    override val narrationTitle get() = WidgetNarration.join(title.plain, message.plain)
    private val firstLabel = first ?: tr("selectWorld.backupJoinConfirmButton")
    private val hasCheckbox = checkbox
    var eraseCache: DialogCheckbox? = null
        private set
    lateinit var confirm: ButtonElement
        private set

    init {
        rebuild()
    }

    override fun rebuild(): Boolean {
        clearWidgets()
        eraseCache = if (hasCheckbox) add(DialogCheckbox(guiRenderer, tr("selectWorld.backupEraseCache"), false, HudCanvas.argb(WorldListSpec.CHECKBOX_LABEL))) else null
        confirm = button(firstLabel) { onProceed(true, eraseCache?.checked == true) }
        button(tr("selectWorld.backupJoinSkipButton")) { onProceed(false, eraseCache?.checked == true) }
        button(tr("gui.cancel")) { onCancel() }
        return true
    }

    override fun layout(width: Int, height: Int) {
        val points = WorldListSpec.backupConfirm(width, lines(message, width - 50).size)
        val widgets = this.widgets
        var index = 0
        eraseCache?.let { move(it, points[0].x, points[0].y); index = 1 }
        for (button in 1..3) widgets.getOrNull(index++)?.let { move(it, points[button].x, points[button].y) }
    }

    override fun drawForeground(canvas: HudCanvas) {
        centred(canvas, title, WorldListSpec.BACKUP_TITLE, titleColor)
        centredLines(canvas, lines(message, width - 50), WorldListSpec.BACKUP_MESSAGE)
    }

    override fun onEscape() = onCancel()
}

/** The recovery screen (statements 46 to 50); [report] opens LibreBlock's issue tracker. */
class RecoveryScreen(guiRenderer: GUIRenderer, private val save: Path, folder: String, report: () -> Unit, private val onRestore: () -> Unit, private val onBack: () -> Unit) : WorldScreen(guiRenderer), EscapeHandler {
    override val narrationTitle get() = WidgetNarration.join(title.plain, message.plain)
    val title: ChatComponent = tr("recover_world.title").bold()
    val message = tr("recover_world.message", TextComponent(folder, color = HudCanvas.argb(WorldListSpec.GRAY)))
    val issues: List<ChatComponent> = listOf(issue(WorldFiles.LEVEL), issue(WorldFiles.LEVEL_OLD))
    val restorable = WorldFiles.restorable(save)
    val report = button(tr("recover_world.bug_tracker"), WorldListSpec.Recovery.BUTTON) { report() }
    val restore = add(TooltipButtonElement(guiRenderer, tr("recover_world.restore"), if (restorable) null else tr("recover_world.no_fallback")) { onRestore() }.apply { size = Vec2f(WorldListSpec.Recovery.BUTTON, ScreenSpec.BUTTON_HEIGHT); disabled = !restorable })
    val back = button(tr("gui.back"), WorldListSpec.Recovery.BUTTON) { onBack() }
    override val keepsState get() = true

    private fun issue(name: String): ChatComponent {
        val file = save.resolve(name)
        val time = try {
            date(Files.getLastModifiedTime(file).toMillis())
        } catch (_: Exception) {
            null
        }
        val error = WorldFiles.issue(file)
        return BaseComponent(colored(tr("recover_world.state_entry", time ?: tr("recover_world.state_entry.unknown")), WorldListSpec.GRAY), TextComponent(" "), if (error == null) colored(tr("recover_world.issue.none"), WorldListSpec.GREEN) else colored(TextComponent(error.toString()), WorldSummary.RED))
    }

    private fun place(width: Int, height: Int): WorldListSpec.Recovery.Column {
        val wrap = width - 50
        val messageLines = lines(message, wrap)
        val issueLines = issues.flatMap { lines(it, wrap) }
        val widest = maxOf(HudCanvas.width(guiRenderer, title), (messageLines + issueLines).maxOfOrNull { HudCanvas.width(guiRenderer, it) } ?: 0, 2 * WorldListSpec.Recovery.BUTTON + WorldListSpec.Recovery.ROW_GAP)
        return WorldListSpec.Recovery.layout(width, height, widest, messageLines.size, issueLines.size)
    }

    override fun layout(width: Int, height: Int) {
        val column = place(width, height)
        move(report, column.report.x, column.report.y)
        move(restore, column.restore.x, column.restore.y)
        move(back, column.back.x, column.back.y)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val column = place(width, height)
        centred(canvas, title, column.title, column.origin.x, column.width)
        for ((index, line) in lines(message, width - 50).withIndex()) centred(canvas, line, column.message + index * ScreenSpec.FONT_HEIGHT, column.origin.x, column.width)
        val issueLines = issues.flatMap { lines(it, width - 50) }
        val block = issueLines.maxOfOrNull { canvas.width(it) } ?: 0
        for ((index, line) in issueLines.withIndex()) canvas.text(line, column.origin.x + (column.width - block) / 2, column.issues + index * ScreenSpec.FONT_HEIGHT)
    }

    override fun onEscape() = onBack()

    companion object {
        private val SHORT = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)

        /** Statement 23: the operating system locale's short date and time in the system time zone. */
        fun date(millis: Long): String = SHORT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
    }
}
