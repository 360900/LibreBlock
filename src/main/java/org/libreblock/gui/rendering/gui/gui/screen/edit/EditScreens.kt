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

import org.libreblock.data.entities.block.JigsawBlockEntity
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.test.TestBlockBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.modding.event.events.CommandSuggestionsEvent
import org.libreblock.modding.event.events.OpenBlockEditorEvent
import org.libreblock.modding.event.events.OpenBookEvent
import org.libreblock.modding.event.events.OpenSignEditorEvent
import org.libreblock.modding.event.events.TestInstanceStatusEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen

/** Opens the book, sign and technical block editor screens (spec ui/book-sign-edit). */
object EditScreens {

    private fun GUIRenderer.open(screen: () -> EditScreen?) {
        context.queue += { screen()?.let { gui.push(it) } }
    }

    fun register(guiRenderer: GUIRenderer) {
        val events = guiRenderer.context.events
        events.listen<OpenBookEvent> {
            guiRenderer.open {
                val session = it.session
                val stack = session.player.items.inventory[it.hand]
                val filtering = session.account.textFiltering
                if (it.editor) {
                    BookContent.writable(stack, filtering)?.let { pages -> BookEditScreen(guiRenderer, it.hand, pages) }
                } else {
                    BookContent.pages(session, stack, filtering)?.let { pages -> BookViewScreen(guiRenderer, pages) }
                }
            }
        }
        events.listen<OpenSignEditorEvent> {
            guiRenderer.open { (it.session.world.getBlockEntity(it.position) as? SignBlockEntity)?.let { entity -> SignEditScreen(guiRenderer, it.position, it.side, entity) } }
        }
        events.listen<OpenBlockEditorEvent> {
            val entity = it.position?.let { position -> it.session.world.getBlockEntity(position) }
            val editor = (entity as? CommandBlockEntity)?.let { command -> CommandBlockEditor.open(it.session, command) }
            guiRenderer.open {
                it.minecart?.let { minecart -> return@open CommandMinecartScreen(guiRenderer, minecart) }
                when (entity) {
                    is CommandBlockEntity -> CommandBlockScreen(guiRenderer, entity, editor ?: return@open null)
                    is JigsawBlockEntity -> JigsawScreen(guiRenderer, entity)
                    is StructureBlockEntity -> StructureBlockScreen(guiRenderer, entity)
                    is TestBlockBlockEntity -> TestBlockScreen(guiRenderer, entity)
                    is TestInstanceBlockBlockEntity -> TestInstanceScreen(guiRenderer, entity)
                    else -> null
                }
            }
        }
        events.listen<TestInstanceStatusEvent> {
            guiRenderer.context.queue += {
                val screen = (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.element as? TestInstanceScreen
                screen?.status(it.status, it.size)
            }
        }
        events.listen<CommandSuggestionsEvent> {
            guiRenderer.context.queue += {
                val screen = (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.element as? AbstractCommandScreen
                screen?.onServerSuggestions(it.id, it.start, it.length, it.matches)
            }
        }
    }
}
