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

package org.libreblock.gui.rendering.gui.gui.screen.social

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialList
import org.libreblock.data.social.SocialList.Tabs
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.spec.IconButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.TabListEntryChangeEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.singleplayer.SingleplayerSessions

/** The All, Muted and Blocked player lists in their 220 wide frame (ui/social-accessibility 1.1 to 1.7). */
class SocialInteractionsScreen(guiRenderer: GUIRenderer, override val backgroundScreen: Screen? = null) : SpecScreen(guiRenderer) {
    override val drawParentBehind get() = backgroundScreen != null
    private val session = context.requireSession()
    private val social = session.social
    private val manager = social.manager
    private var tab = Tabs.ALL
    private var sort = SocialList.Sorts.PRESENCE
    private var query = ""
    private var source: MutableList<SocialList.Entry> = mutableListOf()
    private var shown: MutableList<SocialList.Entry> = mutableListOf()
    private var rows: List<SocialEntryElement> = emptyList()
    private var scroll = 0.0
    private val bar = ScrollArea(0, 0, 0, 0, step = WHEEL_STEP.toDouble())
    private var grab = 0.0f
    private var notice: ChatComponent? = null
    private var footer: ChatComponent? = null
    private val tabs = Tabs.entries.map { add(TabButton(it)) }
    private val sortButton = add(IconButtonElement(guiRenderer, sort.sprite, ICON, ICON, width = SORT, height = SORT) { sort = sort.next(); reload() }).apply {
        cycle = { CycleNarration(tr("gui.friends.sort").plain, tr(sort.label).plain, tr(sort.next().label).plain) }
        iconCycle = true
    }
    private val search = add(TextBoxElement(guiRenderer, onChangeCallback = { onSearch() }, hint = TextComponent(tr("gui.player_interactions.search").message, color = ChatColors.GRAY).italic()).apply { size = Vec2f(SEARCH, SORT) })
    private val listener = session.events.listen<TabListEntryChangeEvent> { event -> context.queue += { update(event) } }
    override val narrationTitle get() = title(session).plain

    private val SocialList.Sorts.sprite get() = "friends/sort_$key"
    private val SocialList.Sorts.label get() = "gui.friends.sort.$key"

    init {
        reload()
        narrateEmpty()
    }

    private fun sources() = SocialList.Sources(session.tabList.uuid.mapValues { it.value.name }, social.seen.toMap(), social.messageSenders(), session.player.uuid)

    private fun select(tab: Tabs, sound: Boolean) {
        if (tab == this.tab) return
        this.tab = tab
        if (sound) WidgetSound.playClick(guiRenderer)
        scroll = 0.0
        reload()
        narrateEmpty()
    }

    private fun onSearch() {
        val query = SocialList.query(search.value)
        if (query == this.query) return
        this.query = query
        reload()
    }

    fun reload() {
        source = SocialList.entries(tab, sources(), manager.muted.toSet(), social::isAccountBlocked)
        shown = SocialList.filter(SocialList.sorted(source, sort), query).toMutableList()
        refresh()
    }

    private fun refresh() {
        val focused = (focusedElement as? SocialEntryElement)?.entry?.uuid
        for (row in rows) {
            row.onMouseLeave()
            remove(row)
        }
        rows = shown.map { entry -> add(SocialEntryElement(guiRenderer, entry, { status(entry) }, ::openOptions)) }
        sortButton.sprite = sort.sprite
        val empty = SocialList.emptyState(tab, source.isEmpty(), shown.isEmpty())
        notice = empty?.let { tr(shownKey(it)) }
        footer = if (empty == null && tab == Tabs.BLOCKED && query.isEmpty()) tr(BLOCKING_HINT) else null
        forceSilentApply()
        rows.find { it.entry.uuid == focused }?.let { focus(it) }
    }

    private fun shownKey(key: String) = if (key == BLOCKED_EMPTY) BLOCKED_EMPTY_TEXT else key

    private fun status(entry: SocialList.Entry): ChatComponent {
        val (presence, wrapper) = SocialList.status(entry, manager.isMuted(entry.uuid), social.isAccountBlocked(entry.uuid))
        return if (wrapper == null) tr(presence) else tr(wrapper, tr(presence))
    }

    private fun narrateEmpty() {
        val blockedEmpty = session.tabList.uuid.keys.none { social.isAccountBlocked(it) }
        val key = SocialList.emptyNarration(tab, search.value, shown.isEmpty(), focusedElement === search, manager.muted.isEmpty(), blockedEmpty) ?: return
        context.narrator.say(NarratorChannels.SYSTEM_NOW, tr(shownKey(key)).plain)
    }

    private fun update(event: TabListEntryChangeEvent) {
        var changed = false
        var population = false
        for ((uuid, update) in event.entries) {
            if (update == null) {
                population = true
                changed = SocialList.leave(source, uuid) or changed
                continue
            }
            val name = update.name ?: continue
            population = true
            changed = SocialList.join(source, shown, uuid, name, tab, manager.isMuted(uuid) || social.isAccountBlocked(uuid), query) or changed
        }
        if (changed) refresh() else if (population) tabs[Tabs.ALL.ordinal].cacheUpToDate = false
    }

    private fun openOptions(entry: SocialList.Entry) {
        guiRenderer.gui.push(PlayerOptionsScreen(guiRenderer, entry) { reload() })
    }

    private fun rects() = rects(width, height)

    private fun listHeight() = if (rows.isEmpty()) 0 else ENTRY_SPACER + rows.size * SocialEntryElement.HEIGHT.toInt() + (footer?.let { FOOTER_PADDING + text(it).size.y.toInt() } ?: 0)

    private fun maxScroll(layout: Layout) = maxOf(0, listHeight() - layout.list.height)

    private fun text(text: ChatComponent) = HudCanvas.textElement(guiRenderer, text, TextRenderProperties(HorizontalAlignments.CENTER), LIST_WIDTH.toFloat())

    override fun layout(width: Int, height: Int) {
        val layout = rects(width, height)
        for ((index, button) in tabs.withIndex()) move(button, layout.tabs[index], layout.tabBar.y)
        move(sortButton, layout.sort.x, layout.sort.y)
        move(search, layout.search.x, layout.search.y)
        scroll = scroll.coerceIn(0.0, maxScroll(layout).toDouble())
        val list = layout.list
        for ((index, row) in rows.withIndex()) {
            val top = list.y + ENTRY_SPACER + index * SocialEntryElement.HEIGHT.toInt() - scroll.toInt()
            move(row, list.x, top, top + SocialEntryElement.HEIGHT >= list.y && top <= list.y + list.height, Rect(list.x - 1, list.y, list.width + 1, list.height))
        }
    }

    override fun drawBackground(canvas: HudCanvas) {
        if (backgroundScreen == null) super.drawBackground(canvas)
        val layout = rects()
        val screen = ScreenCanvas(guiRenderer, canvas.offset, canvas.consumer, canvas.options)
        val frame = layout.frame
        screen.sprite("friends/background", frame.x, frame.y, frame.width, frame.height)
        val header = layout.header
        screen.sprite("friends/background_light", header.x, header.y, header.width, header.height - SEPARATOR)
        screen.sprite("friends/list_separator_top", header.x, header.y + header.height - SEPARATOR, header.width, SEPARATOR)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val layout = rects()
        val title = title(session)
        canvas.text(title, (width - canvas.width(title)) / 2, TITLE_TOP)
        val list = layout.list
        val clipped = ScreenCanvas(guiRenderer, canvas.offset, canvas.consumer, canvas.options).clip(list.x, list.y, list.width + BAR_GAP + ScrollArea.BAR_WIDTH, list.height).hud
        notice?.let { centered(clipped, it, list, list.y + NOTICE_TOP) }
        footer?.let { centered(clipped, it, list, list.y + ENTRY_SPACER + rows.size * SocialEntryElement.HEIGHT.toInt() + FOOTER_PADDING - scroll.toInt()) }
        val bar = bar(layout)
        if (!bar.canScroll) return
        val screen = ScreenCanvas(guiRenderer, canvas.offset, canvas.consumer, canvas.options)
        screen.sprite("widget/scroller_background", bar.barX, list.y, ScrollArea.BAR_WIDTH, list.height)
        screen.sprite("widget/scroller", bar.barX, bar.handleTop, ScrollArea.BAR_WIDTH, bar.handleHeight)
    }

    private fun centered(canvas: HudCanvas, text: ChatComponent, list: Rect, y: Int) {
        val element = text(text)
        canvas.element(element, (list.x + (list.width - element.size.x.toInt()) / 2).toFloat(), y.toFloat())
    }

    /** The scroll bar, kept over a drag, at the current [layout], content and scroll. */
    private fun bar(layout: Layout): ScrollArea {
        val list = layout.list
        bar.x = list.x
        bar.y = list.y
        bar.width = list.width + BAR_GAP + ScrollArea.BAR_WIDTH
        bar.height = list.height
        bar.barX = list.x + list.width + BAR_GAP
        bar.contentHeight = listHeight()
        bar.amount = scroll
        return bar
    }

    private fun scrollTo(value: Double) {
        val layout = rects()
        scroll = value.coerceIn(0.0, maxScroll(layout).toDouble())
        forceSilentApply()
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val list = rects().list
        if (position.x < list.x || position.x >= list.x + list.width + BAR_GAP + ScrollArea.BAR_WIDTH || position.y < list.y || position.y >= list.y + list.height) return super.onScroll(position, scrollOffset)
        scrollTo(scroll - scrollOffset.y * WHEEL_STEP)
        return true
    }

    override fun onNavigated(element: Element) {
        (element as? TabButton)?.let { return select(it.tab, true) }
        val index = rows.indexOf(element).takeIf { it >= 0 } ?: return
        val list = rects().list
        val top = ENTRY_SPACER + index * SocialEntryElement.HEIGHT.toInt()
        val bottom = top + SocialEntryElement.HEIGHT.toInt()
        val target = if (top < scroll) top else if (bottom > scroll + list.height) bottom - list.height else return
        element.onMouseLeave()
        scrollTo(target.toDouble())
        focus(element)
    }

    /** The current tab's button stands for the bar (ui/widgets 81), then the sort button, the search box and the rows. */
    override fun focusOrder(): List<Placed> = placed.filter { it.element === tabs[tab.ordinal] } + placed.filter { it.element !is TabButton && it.visible }

    override fun narratables(): List<NarratableEntry> {
        val hoveredTab = placed.filter { it.visible }.mapNotNull { it.element as? TabButton }.firstOrNull { hovered(it) }
        val focusedTab = focusedElement as? TabButton
        val bar = NarratableEntry(tabs, focusedTab != null, hoveredTab != null) { output ->
            val button = WidgetNarration.narratedRow(output.trigger, hoveredTab, tabs[tab.ordinal]) ?: return@NarratableEntry
            WidgetNarration.tab(output, button.label().plain, "", null, button.tab.ordinal, tabs.size, null, focusedTab != null)
        }
        return listOf(bar) + placed.filter { it.visible && it.element.canFocus && it.element !is TabButton }.map {
            val element = it.element
            if (element is SocialEntryElement) element.narratable() else NarratableEntry.widget(element, element === focusedElement, hovered(element))
        }
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.PRESS && !typing && context.environment.profiles.controls.bindings[BINDING]?.action?.get(KeyActions.PRESS)?.contains(key) == true) {
            close()
            return true
        }
        if (type == KeyChangeTypes.PRESS && tabKey(key)) return true
        val focusedTab = tabs.find { it === focusedElement }
        if (type != KeyChangeTypes.RELEASE && focusedTab != null && (key == KeyCodes.KEY_LEFT || key == KeyCodes.KEY_RIGHT)) {
            val next = tabs.getOrNull(focusedTab.tab.ordinal + if (key == KeyCodes.KEY_LEFT) -1 else 1) ?: return true
            focus(next)
            select(next.tab, true)
            return true
        }
        return super.onKey(key, type)
    }

    /** Control with a digit selects that tab, Control with Tab the next or, with Shift, the previous one (ui/widgets 81). */
    private fun tabKey(key: KeyCodes): Boolean {
        if (!guiRenderer.isKeyDown(ModifierKeys.shortcut())) return false
        if (key == KeyCodes.KEY_TAB) {
            select(Tabs.entries[Math.floorMod(tab.ordinal + if (guiRenderer.isKeyDown(ModifierKeys.SHIFT)) -1 else 1, Tabs.entries.size)], true)
            return true
        }
        val digit = when (key) {
            in KeyCodes.KEY_0..KeyCodes.KEY_9 -> key.ordinal - KeyCodes.KEY_0.ordinal
            in KeyCodes.KEY_KP_0..KeyCodes.KEY_KP_9 -> key.ordinal - KeyCodes.KEY_KP_0.ordinal
            else -> return false
        }
        select(Tabs.entries[minOf(Math.floorMod(digit - 1, 10), Tabs.entries.size - 1)], true)
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val layout = rects()
        val bar = bar(layout)
        if (bar.dragging) {
            if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) bar.release()
            return true
        }
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) {
            if (bar.press(position.x.toDouble(), position.y.toDouble(), WidgetKeys.MOUSE_LEFT)) {
                grab = position.y
                return true
            }
            val content = layout.content
            if (position.x < content.x - OUTSIDE || position.x >= content.x + content.width + OUTSIDE || position.y < content.y - OUTSIDE || position.y >= content.y + content.height + OUTSIDE) {
                close()
                return true
            }
        }
        return super.onMouseAction(position, button, action, count)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        if (!bar.dragging) return super.onMouseMove(position, absolute)
        val bar = bar(rects())
        bar.drag(position.y.toDouble(), (position.y - grab).toDouble())
        grab = position.y
        scrollTo(bar.amount)
        return true
    }

    override fun onClose() {
        super.onClose()
        session.events.unregister(listener)
    }

    /** A 74 or 73 by 20 tab of the bar: sprite by selected and highlighted, label 1 lower when not selected and an underline under the selected one only. */
    inner class TabButton(val tab: Tabs) : Element(guiRenderer), NarratableWidget {
        private var hovered = false
        private var focused = false
        override val canFocus get() = true

        init {
            _size = Vec2f(tab.width, TAB_HEIGHT)
        }

        fun label(): ChatComponent = if (tab == Tabs.ALL) tr(tab.key, SocialList.entries(Tabs.ALL, sources(), emptySet()) { false }.size) else tr(tab.key)

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = ScreenCanvas(guiRenderer, offset, consumer, options)
            val width = size.x.toInt()
            val selected = tab == this@SocialInteractionsScreen.tab
            val highlighted = hovered || (focused && guiRenderer.widgetInput.inputType.isKeyboard)
            canvas.sprite(tabSprite(selected, highlighted), 0, 0, width, TAB_HEIGHT)
            val label = label()
            val textWidth = canvas.width(label)
            val top = if (selected) 0 else 1
            val left = ScrollingLabel.textLeft(1, width - 1, width / 2, textWidth, ScrollingLabel.clock())
            val clip = if (textWidth > width - 2) canvas.clip(1, top, width - 2, TAB_HEIGHT - top) else canvas
            clip.text(label, left, ScrollingLabel.textTop(top, TAB_HEIGHT))
            val color = underlineColor(selected) ?: return
            val underline = minOf(textWidth, width - 4)
            val x = (width - underline) / 2
            canvas.fill(x, TAB_HEIGHT - 2, x + underline, TAB_HEIGHT - 1, color)
        }

        override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.tab(output, label().plain, "", null, tab.ordinal, Tabs.entries.size, null, focused)

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (button == MouseButtons.LEFT && action == MouseActions.PRESS) select(tab, true)
            return true
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            hovered = true
            guiRenderer.requestCursor(this, CursorShapes.HAND)
            cacheUpToDate = false
            return true
        }

        override fun onMouseLeave(): Boolean {
            hovered = false
            guiRenderer.releaseCursor(this)
            cacheUpToDate = false
            return true
        }

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }
    }

    /** Rectangles of the screen for a [width] by [height] GUI. [content] is the tab bar with the tab below it, [frame] the background around it. */
    data class Layout(val content: Rect, val frame: Rect, val tabBar: Rect, val tabs: List<Int>, val header: Rect, val sort: Rect, val search: Rect, val list: Rect)

    companion object {
        const val WIDTH = 220
        const val LIST_WIDTH = 208
        const val TITLE_TOP = 6
        const val HEADER = 21
        const val TOP_MARGIN = -2
        const val BORDER = 8
        const val BOTTOM_MARGIN = 10
        const val TAB_HEIGHT = 20
        const val SPACING = 8
        const val PADDING = 5
        const val GAP = 3
        const val SORT = 20
        const val ICON = 16
        const val SEARCH = 185
        const val SEPARATOR = 2
        const val ENTRY_SPACER = 3
        val WHEEL_STEP = SocialEntryElement.HEIGHT.toInt() / 2
        const val FOOTER_PADDING = 6
        const val NOTICE_TOP = 6
        const val BAR_GAP = 0
        private const val OUTSIDE = 8
        private const val BLOCKED_EMPTY = "gui.player_interactions.empty_blocked"
        private const val BLOCKED_EMPTY_TEXT = "gui.socialInteractions.empty_blocked"
        private const val BLOCKING_HINT = "gui.socialInteractions.blocking_hint"
        val BINDING = libreblock("social_interactions")

        fun tabSprite(selected: Boolean, highlighted: Boolean) = "friends/" + when {
            selected && highlighted -> "tab_focused"
            selected -> "tab_selected"
            highlighted -> "tab_highlighted"
            else -> "tab"
        }

        /** The underline only goes under the selected tab; the tabs of this screen are never inactive, so it is always white. */
        fun underlineColor(selected: Boolean) = if (selected) HudCanvas.WHITE else null

        /** Tab content height H − 65: header 21, margin −2, frame border 8, tab bar 20, spacing 8 and bottom margin 10. */
        fun contentHeight(height: Int) = height - HEADER - TOP_MARGIN - BORDER - TAB_HEIGHT - SPACING - BOTTOM_MARGIN

        fun rects(width: Int, height: Int): Layout {
            val x = (width - WIDTH) / 2
            val y = HEADER + TOP_MARGIN + BORDER
            val tab = y + TAB_HEIGHT + SPACING
            val contentHeight = contentHeight(height)
            val content = Rect(x, y, WIDTH, TAB_HEIGHT + SPACING + contentHeight)
            var left = x
            val tabs = Tabs.entries.map { tab -> left.also { left += tab.width } }
            val headerHeight = PADDING + SORT + PADDING + SEPARATOR
            val row = x + (WIDTH - SORT - GAP - SEARCH) / 2
            val list = Rect(x + (WIDTH - LIST_WIDTH) / 2, tab + headerHeight, LIST_WIDTH, maxOf(0, contentHeight - headerHeight))
            return Layout(
                content,
                Rect(x - BORDER, y - BORDER, WIDTH + 2 * BORDER, content.height + 2 * BORDER + 1),
                Rect(x, y, WIDTH, TAB_HEIGHT),
                tabs,
                Rect(x, tab, WIDTH, headerHeight),
                Rect(row, tab + PADDING, SORT, SORT),
                Rect(row + SORT + GAP, tab + PADDING, SEARCH, SORT),
                list,
            )
        }

        fun titleParts(localServer: Boolean, localMotd: String?, remoteName: String?): Pair<String, String> {
            val name = if (localServer) localMotd else remoteName
            return if (name != null) "gui.player_interactions.title.full" to name else "gui.player_interactions.title" to ""
        }

        fun title(session: PlaySession): ChatComponent {
            val manager = SingleplayerSessions.manager(session)
            val (key, argument) = titleParts(manager != null, manager?.motd, session.server?.name)
            return session.language.forceTranslate(minecraft(key), argument)
        }

        /** On a multiplayer server: remote, or a published hosted world. */
        fun available(session: PlaySession) = SingleplayerSessions.multiplayer(session)

        fun open(guiRenderer: GUIRenderer, keybind: Boolean) {
            val context = guiRenderer.context
            val session = context.session ?: return
            if (!available(session)) {
                val text = session.language.forceTranslate(minecraft("multiplayer.other_players.not_available"))
                session.chat.overlay(text, true)
                context.narrator.say(NarratorChannels.SYSTEM_NOW, text.plain)
                return
            }
            if (keybind) guiRenderer.hud?.get(ToastsElement)?.layout?.dismiss(ToastsElement.Kinds.OTHER_PLAYERS)
            guiRenderer.gui.push(SocialInteractionsScreen(guiRenderer, (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? Screen))
        }

        fun register(guiRenderer: GUIRenderer) {
            guiRenderer.context.input.bindings.register(BINDING, KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_P))) {
                if (guiRenderer.context.session != null && guiRenderer.gui.elementOrder.isEmpty()) guiRenderer.context.queue += { open(guiRenderer, true) }
            }
        }
    }
}
