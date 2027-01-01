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

import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.swing.AbstractAction
import javax.swing.ImageIcon
import javax.swing.JComponent
import javax.swing.JFrame
import javax.swing.KeyStroke
import javax.swing.SwingUtilities
import javax.swing.UIManager

/** The crash window of Swing: Windows, macOS, and Linux with an X server. */
object SwingReportWindow {
    private const val CLIPBOARD_MS = 3_000L
    private var frame: JFrame? = null
    private var copied: StringSelection? = null

    private lateinit var panel: ReportPanel

    private class Host(private val content: WindowContent) : ReportWindow.Actions(content) {
        override val clipboard = try {
            Toolkit.getDefaultToolkit().systemClipboard != null
        } catch (_: Throwable) {
            false
        }

        override fun copy(text: String) {
            val selection = StringSelection(text)
            put(Toolkit.getDefaultToolkit().systemClipboard, selection) { SwingUtilities.invokeLater { lost(selection) } }
            copied = selection
        }

        override fun close() {
            if (!WindowProcess.close(content, copied != null)) WindowProcess.exit()
            Thread { Thread.sleep(WindowProcess.LINGER_MS); WindowProcess.exit() }.start() // Java itself would end without the window
            frame?.dispose()
            frame = null
        }

        override fun later(action: () -> Unit) = SwingUtilities.invokeLater(action)

        override fun resize() = fit(panel.open)
    }

    /** Gives the frame the size the panel wants; one that is [larger] already stays. */
    private fun fit(larger: Boolean) {
        val frame = frame ?: return
        val screen = frame.graphicsConfiguration.bounds
        val insets = frame.insets
        panel.space = Dimension(screen.width - insets.left - insets.right, screen.height - insets.top - insets.bottom)
        fun size(panel: Dimension) = Dimension(
            minOf(panel.width + insets.left + insets.right, screen.width),
            minOf(panel.height + insets.top + insets.bottom, screen.height),
        )
        val wanted = size(panel.wanted())
        frame.minimumSize = size(panel.least())
        if (frame.extendedState and JFrame.MAXIMIZED_BOTH == 0) {
            val width = if (larger) maxOf(wanted.width, frame.width) else wanted.width
            val height = if (larger) maxOf(wanted.height, frame.height) else wanted.height
            val x = frame.x.coerceIn(screen.x, screen.x + screen.width - width)
            val y = frame.y.coerceIn(screen.y, screen.y + screen.height - height)
            frame.setBounds(x, y, width, height)
        }
        frame.validate()
        frame.repaint()
    }

    /** Another program has the clipboard now. */
    private fun lost(selection: StringSelection) {
        if (copied !== selection) return
        copied = null
        if (frame == null) WindowProcess.exit()
    }

    /**
     * Brings [selection] into the [clipboard] and reads it back: X11 tells no failure. Throws when it is not there in time, since the X server or
     * the program that had it before may not answer. [lost] runs once another program has it.
     */
    private fun put(clipboard: Clipboard, selection: StringSelection, lost: () -> Unit) {
        val done = CompletableFuture<Any?>()
        Thread({
            try {
                clipboard.setContents(selection) { _, _ -> lost() }
                done.complete(clipboard.getData(DataFlavor.stringFlavor))
            } catch (error: Throwable) {
                done.completeExceptionally(error)
            }
        }, "Clipboard").apply { isDaemon = true; start() }
        val text = try {
            done.get(CLIPBOARD_MS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            throw IllegalStateException("the clipboard does not answer")
        } catch (error: ExecutionException) {
            throw error.cause!!
        }
        check(text == selection.getTransferData(DataFlavor.stringFlavor)) { "the text does not get there" }
    }

    /**
     * How much larger the text has to be than at 96 dots per inch, beyond the [scale] Java applies by itself: on X11 it only knows whole factors of GNOME,
     * while the other desktops set the resolution of the fonts.
     */
    fun fontScale(dpi: Any?, scale: Double): Float {
        val value = (dpi as? Int)?.takeIf { it > 0 } ?: return 1.0f
        return (value / 1024.0 / 96.0 / scale).toFloat().coerceIn(1.0f, 4.0f)
    }

    fun open(content: WindowContent, report: String, texts: WindowTexts) = SwingUtilities.invokeAndWait {
        UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName()) // the one that needs no library of the system
        val configuration = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val dpi = Toolkit.getDefaultToolkit().getDesktopProperty("gnome.Xft/DPI")
        val actions = Host(content)
        panel = ReportPanel(content, report, actions, fontScale(dpi, configuration.defaultTransform.scaleX), texts)
        val frame = JFrame(texts[WindowContent.TITLE])
        this.frame = frame
        frame.defaultCloseOperation = JFrame.DO_NOTHING_ON_CLOSE
        frame.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(event: WindowEvent) = actions.close()
            override fun windowOpened(event: WindowEvent) {
                if (!ReportWindow.shown()) return frame.dispose()
                panel.requestFocusInWindow()
            }
        })
        frame.iconImages = ReportWindow.ICONS.mapNotNull { ReportWindow.icon(it)?.let { bytes -> ImageIcon(bytes).image } }
        frame.background = ReportPanel.BACKGROUND
        frame.contentPane = panel
        frame.focusTraversalPolicy = panel.focusTraversalPolicy
        frame.rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close")
        frame.rootPane.actionMap.put("close", object : AbstractAction() {
            override fun actionPerformed(event: java.awt.event.ActionEvent?) = actions.close()
        })
        panel.space = configuration.bounds.size
        panel.preferredSize = panel.wanted() // a size that changes again may be lost while the window opens
        frame.pack()
        panel.preferredSize = null
        fit(larger = false)
        frame.setLocationRelativeTo(null)
        frame.isVisible = true
        // over the window of a client that is still there, without staying on top
        frame.isAlwaysOnTop = true
        frame.toFront()
        frame.isAlwaysOnTop = false
    }
}
