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

package org.libreblock.gui.rendering.gui.gui.screen.menu.pause

import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.IconButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Pause
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.gui.screen.statistics.StatisticsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldFlows
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SavingWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The pause screen (spec ui/screens statements 21 to 23); without the menu it only shows "Game Paused". Rebuild class: every return and resize builds its buttons anew (spec ui/gaps A4). */
class PauseMenu(guiRenderer: GUIRenderer, val showMenu: Boolean = true) : SpecScreen(guiRenderer, if (showMenu) Backgrounds.MENU else Backgrounds.NONE) {
    private val local = context.session?.let { SingleplayerSessions.manager(it) } != null
    private val rows: MutableMap<Pause.Row, List<Element>> = LinkedHashMap()

    init {
        guiRenderer.context.session?.camera?.interactions?.use?.cancel()
        build()
    }

    override fun rebuild(): Boolean {
        clearWidgets()
        rows.clear()
        build()
        return true
    }

    /** The label an icon-only button narrates (ui/narration 15, ui/screens 22). */
    private fun IconButtonElement.labelled(key: String) = apply { narrationTitle = { WidgetNarration.buttonTitle(it, it.tr(key)) } }

    private fun build() {
        if (showMenu) {
            rows[Pause.Row.BACK] = listOf(button(tr("menu.returnToGame"), 204) { guiRenderer.gui.pop() })
            rows[Pause.Row.ADVANCEMENTS] = listOf(
                button(tr("gui.advancements"), 98) { AdvancementsScreen.open(guiRenderer) },
                button(tr("gui.stats"), 98) { StatisticsScreen.open(guiRenderer) },
            )
            rows[Pause.Row.ICONS] = listOf(
                add(IconButtonElement.friends(guiRenderer)),
                add(IconButtonElement(guiRenderer, "pause_menu/other_players", 16, 16, disabled = !multiplayer, tooltip = if (multiplayer) null else tr("menu.other_players.no_players")) { SocialInteractionsScreen.open(guiRenderer, false) }.labelled("menu.other_players")),
                add(IconButtonElement(guiRenderer, "pause_menu/bug", 13, 13) { link(BUGS) }.labelled("menu.reportBugs")),
                add(IconButtonElement(guiRenderer, "pause_menu/feedback", 20, 20) { link(FEEDBACK) }.labelled("menu.sendFeedback")),
            )
            customButton()?.let { rows[Pause.Row.CUSTOM] = listOf(it) }
            rows[Pause.Row.OPTIONS] = listOf(
                button(tr("menu.options"), 98) { guiRenderer.gui.push(OptionsMenu(guiRenderer)) },
                button(tr("options.worldOptions.button"), 98) { WorldOptionsScreen.open(guiRenderer) },
            )
            lateinit var disconnect: ButtonElement
            disconnect = button(tr(if (local) "menu.returnToMenu" else "menu.disconnect"), 204) {
                disconnect.disabled = true
                leaveWorld(guiRenderer)
            }
            rows[Pause.Row.DISCONNECT] = listOf(disconnect)
        }
    }

    /** Spec ui/lan-host statement 5: read when the menu is built. */
    private val multiplayer get() = context.session?.let { SingleplayerSessions.multiplayer(it) } == true

    private fun link(url: String) = URLConfirmationDialog(guiRenderer, url, trusted = true).show()

    /** The server's custom options, server links or single addition dialog (spec ui/dialogs statement 42). */
    private fun customButton(): DialogButtonElement? {
        val session = context.session ?: return null
        val id = session.dialogs.pauseScreenDialog(session.serverLinks.isNotEmpty()) ?: return null
        val dialog = try {
            session.dialogs[id]
        } catch (error: Throwable) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not decode dialog $id: $error" }
            null
        } ?: return null
        return add(DialogButtonElement(guiRenderer, dialog.buttonTitle, CUSTOM_WIDTH, tr("menu.custom_options.tooltip")) { DialogScreens.open(guiRenderer, dialog) })
    }

    val buttons get() = rows.values.flatten()

    override fun layout(width: Int, height: Int) {
        if (!showMenu) return
        val layout = Pause.layout(width, height, Pause.Row.CUSTOM in rows, true)
        for ((row, elements) in rows) {
            val positions = if (row == Pause.Row.ICONS) layout.icons else layout.widgets[row] ?: continue
            for ((index, element) in elements.withIndex()) move(element, positions[index].x, positions[index].y)
        }
    }

    /** The now-playing panel at (0, 0) (statement 23). */
    private fun drawNowPlaying(canvas: HudCanvas) {
        val audio = context.environment.profiles.audio
        if (!ToastSpec.NowPlaying.pause(audio.musicToast, audio.volume.master * audio.volume.music, showMenu)) return
        val toasts = guiRenderer.hud?.get(ToastsElement)?.layout ?: return
        toasts.drawNowPlaying(ScreenCanvas(guiRenderer, canvas.offset, canvas.consumer, canvas.options), 0.0f, toasts.track() ?: return)
    }

    override val animated get() = showMenu && context.environment.profiles.audio.musicToast.pauseMenu

    override val narrationTitle get() = tr(if (showMenu) "menu.game" else "menu.paused").plain

    override fun drawBackground(canvas: HudCanvas) {
        super.drawBackground(canvas)
        drawNowPlaying(canvas)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr(if (showMenu) "menu.game" else "menu.paused")
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), if (showMenu) Pause.TITLE_MENU_Y else Pause.TITLE_PLAIN_Y)
    }

    companion object : GUIBuilder<LayoutedGUIElement<PauseMenu>> {
        private const val CUSTOM_WIDTH = 204

        /** LibreBlock's own pages in place of the publisher's bug tracker and feedback site (statement 22). */
        const val BUGS = WorldFlows.BUG_TRACKER
        const val FEEDBACK = "https://github.com/360900/LibreBlock/issues/new"

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<PauseMenu> {
            return LayoutedGUIElement(PauseMenu(guiRenderer))
        }

        /**
         * Leaves the world: a hosted world closes the connection, removes the guests on the render thread so no frame is drawn meanwhile
         * (waiting for the host at most [SingleplayerManager.GUEST_REMOVAL_LIMIT]), then shows "Saving world" until its server has shut down,
         * then a new "Saving world" for one more drawn frame, then the title screen; a server disconnects, to the title screen with [title].
         */
        fun leaveWorld(guiRenderer: GUIRenderer, title: Boolean = false) {
            val session = guiRenderer.context.session ?: return
            val client = guiRenderer.context.rendering.client
            val manager = SingleplayerSessions.manager(session)
            if (manager != null) {
                guiRenderer.context.queue += {
                    if (client == null) {
                        session.terminate()
                        manager.stopAsync()
                    } else {
                        manager.detach()
                        val context = guiRenderer.context
                        Thread({
                            client.suspendPlay {
                                manager.departGuests()
                                it.gui.push(SavingWorldScreen(it, manager))
                            }
                            manager.saveAndStop()
                            client.suspendPlay { it.gui.push(WorldMessageScreen(it, ScreenText.tr(it.context, SAVING))) }
                            // the screen's mesh is built in the frame after the push, so the title screen waits for two drawn frames
                            context.afterFrame += { context.afterFrame += { client.backToTitle() } }
                        }, "singleplayer-save-quit").apply {
                            isDaemon = true
                            start()
                        }
                    }
                }
                return
            }
            when {
                client == null -> session.terminate()
                title -> guiRenderer.context.queue += { client.leavePlay() }
                else -> client.disconnectToMultiplayer()
            }
        }

        const val SAVING = "menu.savingLevel"
    }
}
