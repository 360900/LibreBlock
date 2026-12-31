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
import java.awt.Container
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FocusTraversalPolicy
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Insets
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
import javax.swing.JLabel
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
    content: WindowContent,
    private val report: String,
    private val actions: ReportWindow.Actions,
    private val fontScale: Float = 1.0f,
) : JPanel(BorderLayout(0, 0)) {
    /** The component with the keyboard where no window of Swing knows it */
    var focused: Component? = null

    /** Whether the details are shown */
    var open = false
        private set
    internal val status = label(" ", 13.0f)

    val details = JTextArea(ReportWindow.preview(report, content.file)).apply {
        isEditable = false
        font = font(Font.MONOSPACED, 13.0f)
        margin = Insets(size(6), size(8), size(6), size(8))
        colors(this, FIELD)
        caretColor = ACCENT
        selectionColor = SELECTION
        selectedTextColor = TEXT
        caretPosition = 0
        // Tab goes on to the next component and Enter to the default button: nothing is typed here
        setFocusTraversalKeys(java.awt.KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null)
        setFocusTraversalKeys(java.awt.KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null)
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "none")
        actionMap.put(DefaultEditorKit.copyAction, object : AbstractAction() {
            override fun actionPerformed(event: java.awt.event.ActionEvent?) = copySelection()
        })
        addFocusListener(object : FocusAdapter() {
            override fun focusGained(event: FocusEvent) {
                caret.isVisible = true // a text that can not be changed shows none by itself
            }
        })
        getAccessibleContext().accessibleName = "Details"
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
    val file = content.file?.let { file -> if (actions.system.texts) link(content.place!!) { open(file, "the report") } else null }
    val toggle = button(SHOW) { toggle() }
    val copy = if (actions.clipboard) button("Copy report") { if (put(report)) say("The report is in the clipboard.") } else null
    val folder = content.file?.takeIf { actions.system.folders }?.let { file -> button("Open folder") { open(ReportWindow.folder(file), "the folder") } }
    val issue = if (actions.clipboard && actions.system.browser) button("Report") { report() } else null
    val restart = content.restart?.let { button("Restart") { restart() } }
    val close = button(EXIT) { actions.close() }.apply { border = Ring(this, ACCENT, this@ReportPanel.size(6), this@ReportPanel.size(18)) }

    private val buttons = row(listOfNotNull(copy, folder, issue, restart, close))

    /** What takes the keyboard, in the order of Tab. */
    val stops: List<JComponent> get() = listOfNotNull(file, toggle, details.takeIf { open }, copy, folder, issue, restart, close)

    init {
        colors(this, BACKGROUND)
        border = EmptyBorder(size(14), size(20), size(14), size(20))
        val top = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            isOpaque = false
            add(text(content.header, 20.0f, Font.BOLD))
            content.description?.let {
                add(gap(6))
                add(text(it))
            }
            add(gap(10))
            if (content.file == null) {
                add(text("The report could not be saved, only this window has it."))
            } else {
                add(text("The report is saved here:"))
                add(file ?: text(content.place!!))
            }
            add(gap(12))
            add(toggle.apply { alignmentX = Component.LEFT_ALIGNMENT })
            add(gap(8))
        }
        add(top, BorderLayout.NORTH)
        scroll.isVisible = false
        add(scroll, BorderLayout.CENTER)
        add(JPanel(BorderLayout(0, size(6))).apply {
            isOpaque = false
            border = EmptyBorder(this@ReportPanel.size(6), 0, 0, 0)
            add(status, BorderLayout.NORTH)
            add(buttons, BorderLayout.EAST)
        }, BorderLayout.SOUTH)
        isFocusCycleRoot = true
        focusTraversalPolicy = object : FocusTraversalPolicy() {
            private fun step(component: Component, step: Int): Component {
                var next = component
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
            override fun getDefaultComponent(root: Container) = close
        }
    }

    /** The size that shows everything, with some lines of the details when they are open. */
    fun wanted() = if (open) Dimension(maxOf(size(800), least().width), size(640)) else least()

    /** The smallest size with all texts and buttons. */
    fun least(): Dimension {
        val width = maxOf(size(WIDTH), buttons.preferredSize.width + insets.left + insets.right)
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
        toggle.text = if (open) HIDE else SHOW
        actions.resize()
        if (open) scroll.viewport.viewPosition = Point(0, 0) // the caret hides the margin
    }

    fun copySelection() {
        details.selectedText?.let(::put)
    }

    /** Copies [text], or says why not. Most programs take a zero as the end of it. */
    private fun put(text: String) = try {
        actions.copy(text.replace('\u0000', '\u2400'))
        true
    } catch (error: Throwable) {
        say("The report can not be copied: ${error.message ?: error}")
        false
    }

    /** Nothing is sent: the player pastes the report into the page. */
    private fun report() {
        if (!put(report)) return
        say("The report is in the clipboard: paste it into the page that opens.")
        open(WindowContent.ISSUES, WindowContent.ISSUES)
    }

    private fun restart() {
        restart!!.isEnabled = false
        say("LibreBlock starts again as soon as it has ended…")
        actions.restart {
            restart.isEnabled = true
            say("LibreBlock can not be started: ${it.message ?: it}")
        }
    }

    /** Shows and announces [text] over the buttons. */
    private fun say(text: String) {
        status.text = HomePath.hide(text)
        status.accessibleContext.accessibleName = status.text
    }

    private fun open(target: String, name: String) {
        val failed = { say("No program opens $name.") }
        try {
            actions.open(target, failed)
        } catch (_: Throwable) {
            failed()
        }
    }

    private fun size(pixels: Int) = Math.round(pixels * fontScale)

    private fun font(family: String, size: Float, style: Int = Font.PLAIN) = Font(family, style, 1).deriveFont(size * fontScale)

    private fun gap(height: Int) = Box.createVerticalStrut(size(height))

    private fun colors(component: JComponent, background: Color) {
        component.background = background
        component.foreground = TEXT
        component.putClientProperty(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    }

    private fun label(text: String, size: Float, style: Int = Font.PLAIN) = JLabel(text).apply {
        putClientProperty("html.disable", true)
        colors(this, BACKGROUND)
        font = font(Font.SANS_SERIF, size, style)
        alignmentX = Component.LEFT_ALIGNMENT
        minimumSize = Dimension(0, minimumSize.height)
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
            horizontalAlignment = LEFT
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
            BasicGraphicsUtils.drawString(this, graphics as Graphics2D, shown, insets.left.toFloat(), (insets.top + metrics.ascent).toFloat())
        }

        override fun getAccessibleContext() = accessibleContext ?: object : AccessibleJButton() {
            override fun getAccessibleRole(): AccessibleRole = AccessibleRole.HYPERLINK
        }.also { accessibleContext = it }
    }

    /** Enter presses the button with the keyboard, not only the default one. */
    private fun press(button: JButton) {
        button.inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "press")
        button.actionMap.put("press", object : AbstractAction() {
            override fun actionPerformed(event: java.awt.event.ActionEvent?) = button.doClick(0)
        })
    }

    private fun row(buttons: List<JComponent>) = JPanel().apply {
        layout = BoxLayout(this, BoxLayout.X_AXIS)
        isOpaque = false
        for ((index, button) in buttons.withIndex()) {
            if (index > 0) add(Box.createHorizontalStrut(this@ReportPanel.size(8)))
            add(button)
        }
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
        const val SHOW = "Show details"
        const val HIDE = "Hide details"
        private const val EXIT = "Exit"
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
