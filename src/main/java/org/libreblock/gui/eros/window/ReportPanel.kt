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


package org.libreblock.gui.eros.window

import org.libreblock.util.crash.HomePath
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.ComponentOrientation
import java.awt.Container
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FocusTraversalPolicy
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Insets
import java.awt.LayoutManager
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.KeyEvent
import javax.accessibility.AccessibleRole
import javax.swing.AbstractAction
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTextArea
import javax.swing.KeyStroke
import javax.swing.ScrollPaneConstants
import javax.swing.border.AbstractBorder
import javax.swing.border.EmptyBorder
import javax.swing.plaf.basic.BasicButtonUI
import javax.swing.plaf.basic.BasicGraphicsUtils
import javax.swing.plaf.basic.BasicScrollBarUI
import javax.swing.text.DefaultEditorKit

/** All of a report window but its frame: a window of Swing holds it, or it is painted into one of GLFW. */
class ReportPanel(
    private val content: WindowContent,
    report: String,
    private val actions: ReportWindow.Actions,
    private val fontScale: Float = 1.0f,
    private val texts: WindowTexts = WindowTexts.ENGLISH,
) : JPanel(BorderLayout(0, 0)) {
    /** The component with the keyboard where no window of Swing knows it */
    var focused: Component? = null

    /** Whether the details are shown */
    var open = false
        private set
    internal val status = text(" ", 13.0f)

    /** The most the screen has for this panel. */
    var space = Dimension(Int.MAX_VALUE, Int.MAX_VALUE)

    /** Without the names: what is shown is what is given out. */
    private val report = content.names.hide(report)
    val details = field(ReportWindow.preview(this.report, content.file, texts), Font.MONOSPACED, texts["crash.details"])

    /** Where to report, shown when nothing opens it */
    val address = field(WindowContent.ISSUES, Font.SANS_SERIF, texts["crash.report"]).apply {
        alignmentX = Component.LEFT_ALIGNMENT
        isVisible = false
    }
    val scroll = JScrollPane(this.details).apply {
        border = Ring(this@ReportPanel.details, LINE)
        colors(this, FIELD)
        colors(viewport, FIELD)
        for (bar in listOf(verticalScrollBar, horizontalScrollBar)) {
            bar.setUI(Bar())
            bar.unitIncrement = size(16)
            colors(bar, FIELD)
        }
        verticalScrollBar.preferredSize = Dimension(size(12), 0)
        horizontalScrollBar.preferredSize = Dimension(0, size(12))
        setCorner(ScrollPaneConstants.LOWER_RIGHT_CORNER, JPanel().also { colors(it, FIELD) })
    }
    /** A link where a program opens it, else only its text */
    val file = content.file?.let { file -> if (actions.system.texts) link(content.place!!) { open(file) { say(texts["crash.file.failed"]) } } else null }
    val toggle = button(texts[SHOW]) { toggle() }
    val copy = if (content.reported && actions.clipboard) button(texts["crash.copy"]) { if (put(this.report)) say(texts["crash.copy.done"]) } else null
    val folder = content.file?.takeIf { actions.system.folders }?.let { file -> button(texts["crash.folder"]) { open(ReportWindow.folder(file)) { say(texts["crash.folder.failed"]) } } }
    private val browser = copy != null && actions.system.browser
    val issue = if (copy != null) button(texts["crash.report"]) { report() } else null
    val restart = content.restart?.let { button(texts["crash.restart"]) { restart() } }
    val close = button(texts["crash.exit"]) { actions.close() }

    private val buttons = Row(listOfNotNull(copy, folder, issue, restart, close))

    /** What takes the keyboard, in the order of Tab. */
    val stops: List<JComponent>
        get() = listOfNotNull(file, toggle.takeIf { it.parent != null }, details.takeIf { open }, address.takeIf { it.isVisible }, copy, folder, issue, restart, close)

    init {
        colors(this, BACKGROUND)
        border = EmptyBorder(size(14), size(20), size(14), size(20))
        val top = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            isOpaque = false
            add(text(texts[content.header], 20.0f, Font.BOLD))
            content.description?.let {
                add(gap(6))
                add(text(texts[it]))
            }
            add(gap(10))
            if (content.reported) {
                if (content.file == null) {
                    add(text(texts["crash.report.unsaved"]))
                } else {
                    add(text(texts["crash.report.saved"]))
                    add(file ?: text(content.place!!))
                }
                add(gap(12))
            } else if (this@ReportPanel.report.isBlank()) return@apply
            add(JPanel(BorderLayout()).apply {
                isOpaque = false
                alignmentX = Component.LEFT_ALIGNMENT
                add(toggle, BorderLayout.LINE_START)
            })
            add(gap(8))
        }
        add(top, BorderLayout.NORTH)
        scroll.isVisible = false
        add(scroll, BorderLayout.CENTER)
        add(JPanel(BorderLayout(0, size(6))).apply {
            isOpaque = false
            border = EmptyBorder(this@ReportPanel.size(6), 0, 0, 0)
            add(JPanel().apply {
                layout = BoxLayout(this, BoxLayout.Y_AXIS)
                isOpaque = false
                add(status)
                add(address)
            }, BorderLayout.NORTH)
            add(buttons, BorderLayout.CENTER)
        }, BorderLayout.SOUTH)
        if (texts.rightToLeft) turn(this)
        // has the keyboard at first: nothing is pressed by accident
        isFocusable = true
        isFocusTraversalPolicyProvider = true
        getAccessibleContext().accessibleName = texts[content.header]
        focusTraversalPolicy = object : FocusTraversalPolicy() {
            private fun step(component: Component, step: Int): Component {
                var next = component
                if (next !in stops) return if (step > 0) stops.first() else stops.last()
                repeat(stops.size) {
                    next = stops[(stops.indexOf(next) + step).mod(stops.size)]
                    if (next.isEnabled) return next
                }
                return close
            }

            override fun getComponentAfter(root: Container, component: Component) = step(component, 1)
            override fun getComponentBefore(root: Container, component: Component) = step(component, -1)
            override fun getFirstComponent(root: Container) = stops.first()
            override fun getLastComponent(root: Container) = stops.last()
            override fun getDefaultComponent(root: Container) = this@ReportPanel
        }
    }

    /** The size that shows everything, with some lines of the details when they are open. */
    fun wanted(): Dimension {
        val least = least()
        val wanted = if (open) Dimension(maxOf(size(800), least.width), size(640)) else least
        return Dimension(minOf(wanted.width, space.width), minOf(wanted.height, space.height))
    }

    /** The smallest size with all texts and buttons. */
    fun least(): Dimension {
        val width = minOf(maxOf(size(WIDTH), buttons.line + insets.left + insets.right), space.width)
        val before = size
        setSize(width, size(640)) // the height of the texts follows from it
        layout(this)
        val height = preferredSize.height
        size = before
        return Dimension(width, if (open) maxOf(size(400), minimumLayoutSize()) else height)
    }

    private fun minimumLayoutSize(): Int {
        val parts = listOf(BorderLayout.NORTH, BorderLayout.SOUTH).sumOf { (layout as BorderLayout).getLayoutComponent(it).preferredSize.height }
        return insets.top + insets.bottom + parts + size(120)
    }

    private fun toggle() {
        open = !open
        scroll.isVisible = open
        toggle.text = texts[if (open) HIDE else SHOW]
        actions.resize()
        if (open) scroll.viewport.viewPosition = Point(0, 0) // the caret hides the margin
    }

    /** Copies what is selected in [field]. */
    fun copySelection(field: JTextArea = details) {
        val text = field.selectedText ?: return
        put(text)
    }

    /** Copies [text], or says why not. Most programs take a zero as the end of it. */
    private fun put(text: String) = try {
        actions.copy(text.replace('\u0000', '\u2400'))
        true
    } catch (error: Throwable) {
        say(texts["crash.copy.failed", error.message ?: "$error"])
        false
    }

    /** Nothing is sent: the player pastes the report into the page. */
    private fun report() {
        if (!put(report)) return
        if (!browser) return tell()
        say(texts["crash.report.paste"])
        open(WindowContent.ISSUES, ::tell)
    }

    /** No program opens the page: the player has to. */
    private fun tell() {
        address.isVisible = true
        say(texts["crash.report.address"])
        actions.resize()
    }

    private fun restart() {
        restart!!.isEnabled = false
        say(texts["crash.restart.waiting"])
        actions.restart {
            restart.isEnabled = true
            say(texts["crash.restart.failed", it.message ?: "$it"])
        }
    }

    /** Shows and announces [text] over the buttons. */
    private fun say(text: String) {
        status.text = HomePath.hide(text)
        status.accessibleContext.accessibleName = status.text
        if (status.preferredSize.height > status.height) actions.resize()
    }

    private fun open(target: String, failed: () -> Unit) {
        try {
            actions.open(target, failed)
        } catch (_: Throwable) {
            failed()
        }
    }

    private fun size(pixels: Int) = Math.round(pixels * fontScale)

    private fun font(family: String, size: Float, style: Int = Font.PLAIN) = Font(WindowFont.family(family), style, 1).deriveFont((if (WindowFont.own == null) size else WindowFont.PIXELS.toFloat()) * fontScale)

    private fun gap(height: Int) = Box.createVerticalStrut(size(height))

    private fun colors(component: JComponent, background: Color) {
        component.background = background
        component.foreground = TEXT
        component.putClientProperty(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    }

    /** Text to select and copy. */
    private fun field(text: String, family: String, name: String) = object : JTextArea(text) {
        override fun getMaximumSize() = Dimension(Int.MAX_VALUE, preferredSize.height)
    }.apply {
        isEditable = false
        font = font(family, 13.0f)
        margin = Insets(size(6), size(8), size(6), size(8))
        colors(this, FIELD)
        caretColor = ACCENT
        selectionColor = SELECTION
        selectedTextColor = TEXT
        caretPosition = 0
        // Tab goes on to the next component and Enter does nothing: nothing is typed here
        setFocusTraversalKeys(java.awt.KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null)
        setFocusTraversalKeys(java.awt.KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null)
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "none")
        actionMap.put(DefaultEditorKit.copyAction, object : AbstractAction() {
            override fun actionPerformed(event: java.awt.event.ActionEvent?) = copySelection(this@apply)
        })
        addFocusListener(object : FocusAdapter() {
            override fun focusGained(event: FocusEvent) {
                caret.isVisible = true // a text that can not be changed shows none by itself
            }
        })
        getAccessibleContext().accessibleName = name
    }

    /** From right to left, but for the report, paths and addresses. */
    private fun turn(component: Component) {
        if (component === scroll || component === address) return
        component.componentOrientation = ComponentOrientation.RIGHT_TO_LEFT
        if (component is Container) component.components.forEach(::turn)
    }

    /** Text that wraps. */
    private fun text(text: String, size: Float = 14.0f, style: Int = Font.PLAIN) = object : JTextArea(text) {
        override fun getMaximumSize() = Dimension(Int.MAX_VALUE, preferredSize.height)
    }.apply {
        colors(this, BACKGROUND)
        font = font(Font.SANS_SERIF, size, style)
        isEditable = false
        isFocusable = false
        isOpaque = false
        lineWrap = true
        wrapStyleWord = true
        border = null
        alignmentX = Component.LEFT_ALIGNMENT
    }

    private fun button(text: String, click: () -> Unit): JButton = object : JButton(text) {
        init {
            setUI(BasicButtonUI())
            putClientProperty("html.disable", true)
            colors(this, BUTTON)
            font = font(Font.SANS_SERIF, 14.0f)
            border = Ring(this, LINE, this@ReportPanel.size(6), this@ReportPanel.size(14))
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            isRolloverEnabled = true
            addActionListener { click() }
            press(this)
        }

        override fun paintComponent(graphics: Graphics) {
            background = if (model.isArmed && model.isPressed) PRESSED else if (model.isRollover) HOVER else BUTTON
            super.paintComponent(graphics)
        }
    }

    private fun link(text: String, click: () -> Unit) = object : JButton(text) {
        init {
            setUI(BasicButtonUI())
            putClientProperty("html.disable", true)
            colors(this, BACKGROUND)
            foreground = ACCENT
            font = font(Font.SANS_SERIF, 14.0f)
            isOpaque = false
            isContentAreaFilled = false
            horizontalAlignment = LEADING
            border = Ring(this, null, this@ReportPanel.size(2), this@ReportPanel.size(2))
            alignmentX = Component.LEFT_ALIGNMENT
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { click() }
            press(this)
        }

        override fun getMinimumSize() = Dimension(0, super.getMinimumSize().height) // a long path is cut, not the window widened

        /** The start of a path goes first, the name of the file tells more. */
        override fun paintComponent(graphics: Graphics) {
            val metrics = getFontMetrics(font)
            val space = width - insets.left - insets.right
            var shown = text
            while (metrics.stringWidth(shown) > space && shown.length > 2) shown = "…" + shown.drop(2)
            graphics.color = foreground
            graphics.font = font
            val left = if (componentOrientation.isLeftToRight) insets.left else width - insets.right - metrics.stringWidth(shown)
            BasicGraphicsUtils.drawString(this, graphics as Graphics2D, shown, left.toFloat(), (insets.top + metrics.ascent).toFloat())
        }

        override fun getAccessibleContext() = accessibleContext ?: object : AccessibleJButton() {
            override fun getAccessibleRole(): AccessibleRole = AccessibleRole.HYPERLINK
        }.also { accessibleContext = it }
    }

    /** Enter presses the button with the keyboard: there is no default one. */
    private fun press(button: JButton) {
        button.inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "press")
        button.actionMap.put("press", object : AbstractAction() {
            override fun actionPerformed(event: java.awt.event.ActionEvent?) = button.doClick(0)
        })
    }

    /** [buttons] at the end of a line, of more than one where the screen is too narrow. */
    private inner class Row(buttons: List<JComponent>) : JPanel(null), LayoutManager {
        private val gap = this@ReportPanel.size(8)

        /** The width of all beside each other. */
        val line get() = width(components.asList())

        init {
            isOpaque = false
            buttons.forEach(::add)
            layout = this
        }

        private fun width(line: List<Component>) = line.sumOf { it.preferredSize.width } + gap * (line.size - 1)

        private fun lines(): List<List<Component>> {
            val space = this@ReportPanel.run { if (width > 0) width - insets.left - insets.right else Int.MAX_VALUE }
            val lines = mutableListOf(mutableListOf<Component>())
            for (button in components) {
                if (lines.last().isNotEmpty() && width(lines.last() + button) > space) lines += mutableListOf<Component>()
                lines.last() += button
            }
            return lines
        }

        override fun preferredLayoutSize(parent: Container): Dimension {
            val lines = lines()
            return Dimension(lines.maxOf(::width), lines.sumOf { line -> line.maxOf { it.preferredSize.height } } + gap * (lines.size - 1))
        }

        override fun minimumLayoutSize(parent: Container) = preferredLayoutSize(parent)

        override fun layoutContainer(parent: Container) {
            var y = 0
            for (line in lines()) {
                var x = maxOf(width - width(line), 0)
                for (button in line) {
                    val size = button.preferredSize
                    val shown = minOf(size.width, width)
                    button.setBounds(if (componentOrientation.isLeftToRight) x else width - x - shown, y, shown, size.height)
                    x += shown + gap
                }
                y += line.maxOf { it.height } + gap
            }
        }

        override fun addLayoutComponent(name: String?, component: Component) = Unit
        override fun removeLayoutComponent(component: Component) = Unit
    }

    fun hasKeyboard(component: Component) = component.hasFocus() || focused === component

    /** A line around [owner], thicker and brighter while it has the keyboard. */
    private inner class Ring(private val owner: Component, private val color: Color?, vertical: Int = 2, horizontal: Int = 2) : AbstractBorder() {
        private val vertical = maxOf(vertical, 2)
        private val horizontal = maxOf(horizontal, 2)

        override fun paintBorder(component: Component, graphics: Graphics, x: Int, y: Int, width: Int, height: Int) {
            val keyboard = hasKeyboard(owner)
            graphics.color = if (keyboard) TEXT else color ?: return
            graphics.drawRect(x, y, width - 1, height - 1)
            if (keyboard) graphics.drawRect(x + 1, y + 1, width - 3, height - 3)
        }

        override fun getBorderInsets(component: Component, insets: Insets) = insets.apply { set(vertical, horizontal, vertical, horizontal) }
    }

    private class Bar : BasicScrollBarUI() {
        override fun configureScrollBarColors() {
            trackColor = FIELD
            thumbColor = LINE
        }

        private fun none() = JButton().apply {
            preferredSize = Dimension(0, 0)
            minimumSize = preferredSize
            maximumSize = preferredSize
        }

        override fun createDecreaseButton(orientation: Int) = none()
        override fun createIncreaseButton(orientation: Int) = none()

        override fun paintThumb(graphics: Graphics, component: JComponent, bounds: Rectangle) {
            graphics.color = if (isDragging || isThumbRollover) HOVER else LINE
            graphics.fillRect(bounds.x + 2, bounds.y + 2, bounds.width - 4, bounds.height - 4)
        }
    }

    companion object {
        const val SHOW = "crash.details.show"
        const val HIDE = "crash.details.hide"
        private const val WIDTH = 600
        val BACKGROUND = Color(0x1C1F24)
        val FIELD = Color(0x121418)
        val BUTTON = Color(0x2E333B)
        val HOVER = Color(0x59616E)
        val PRESSED = Color(0x1C6B5B)
        val LINE = Color(0x6B7482)
        val TEXT = Color(0xF2F2F2)
        val ACCENT = Color(0x6FE0BD)
        val SELECTION = Color(0x1C6B5B)

        /** Lays out everything in [container], which no window does for a panel without one. */
        fun layout(container: Container) = repeat(2) { // the height of a text that wraps follows from the width of the first time
            forget(container)
            arrange(container)
        }

        /** The sizes from before, of all: a parent asks its children first. */
        private fun forget(container: Container) {
            container.invalidate()
            for (child in container.components) if (child is Container) forget(child)
        }

        private fun arrange(container: Container) {
            container.doLayout()
            for (child in container.components) if (child is Container) arrange(child)
        }
    }
}
