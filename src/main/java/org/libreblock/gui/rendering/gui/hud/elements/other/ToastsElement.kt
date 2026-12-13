/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.other

import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.text.TextComponent
import org.libreblock.data.tutorial.Tutorial
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.audio.MusicToasts
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec.Visibility
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.modding.event.events.SystemToastEvent
import org.libreblock.modding.event.events.RecipeNotificationEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.TickUtil
import org.libreblock.protocol.protocol.buffers.play.CompositeSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.FurnaceRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.protocol.buffers.play.RecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapedRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.SlotDisplay
import org.libreblock.protocol.protocol.buffers.play.SmithingRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.StonecutterRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.WithRemainderSlotDisplay
import org.libreblock.util.Initializable
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import java.util.concurrent.ConcurrentLinkedQueue

/** Toasts at the top right (spec ui/screens statements 65 to 70) and the now-playing toast at the top left (statement 72). */
class ToastsElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, Initializable, AsyncDrawable {
    abstract inner class Toast {
        abstract val width: Int
        abstract val height: Int
        open val sound: ResourceLocation? get() = null
        open val kind: Any? get() = null
        abstract fun wanted(time: Long): Visibility
        abstract fun draw(canvas: HudCanvas, x: Float, y: Float, time: Long)
    }

    private class Visible(val toast: ToastsElement.Toast, val slot: Int) {
        val animation = ToastSpec.Animation()
    }

    private val pending = ConcurrentLinkedQueue<() -> Unit>()
    private val queue = ArrayList<Toast>()
    private val visible = ArrayList<Visible>()
    private val occupied = BooleanArray(ToastSpec.SLOTS)
    private val multiplier get() = guiRenderer.environment.profiles.gui.hud.notificationDisplayTime.toDouble()
    private val audio get() = guiRenderer.environment.profiles.audio
    val nowPlaying = ToastSpec.NowPlaying.Panel()

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun postInit() {
        context.narrator.toast = { title, message -> add(SystemToast(Kinds.NARRATOR, tr(title), message.firstOrNull()?.let { tr(it) })) }
        val session = context.session ?: return
        Tutorial.instance.host = TutorialHost(session, this)
        session.world.music.toast = { track -> pending += { if (track != null && audio.musicToast.pauseMenu) nowPlaying.show(System.currentTimeMillis()) else nowPlaying.hide() } }
        audio::musicToast.observeRendering(this, context = context) { option -> pending += { musicToast(option) } }
        session.advancements.toasts = { node -> node.advancement.display?.let { add(AdvancementToast(it.title, it.frame, icon(session, it.icon))) } }
        session.events.listen<SystemToastEvent> { system(it) }
        session.secureChat.toast?.let { system(it) }
    }

    private fun system(event: SystemToastEvent) {
        if (event.take()) add(SystemToast(null, event.title, event.message, event.time > ToastSpec.DURATION_MS))
    }

    fun add(toast: Toast) {
        pending += { enqueue(toast) }
    }

    private fun tr(key: String) = ScreenText.tr(context, key)

    /** The Music Toast option changed (sound/music-jukebox rule 13). */
    private fun musicToast(option: MusicToasts) {
        if (!option.pauseMenu) return nowPlaying.destroy()
        if (option.toast && audio.volume.master * audio.volume.music > 0.0f) nowPlaying.show(System.currentTimeMillis())
    }

    /** The name of the playing music track, null while none plays. */
    fun track(): ChatComponent? {
        val world = context.session?.world ?: return null
        val file = world.music.instance?.let { world.audio?.variant(it) } ?: return null
        return tr(MusicToasts.key(file))
    }

    /** The now-playing panel with its left edge at [x] and its top at 0 (statement 72). */
    fun drawNowPlaying(canvas: ScreenCanvas, x: Float, track: ChatComponent) {
        val panel = canvas.translate(x, 0.0f)
        panel.sprite("toast/now_playing", 0, 0, ToastSpec.NowPlaying.width(canvas.width(track)), ToastSpec.NowPlaying.HEIGHT)
        panel.animated("icon/music_notes", 7, 7, 16, 16, ToastSpec.NowPlaying.tint(nowPlaying.step), System.currentTimeMillis() / TickUtil.INTERVAL.inWholeMilliseconds)
        panel.text(track, 30, 11, ToastSpec.NowPlaying.TEXT)
    }

    /** The other players tutorial on the first remote server (ui/social-accessibility 1.1, other/gaps-6 statements 48 and 49). */
    fun firstServer(session: PlaySession) {
        val option = GameOptionsManager.options.joinedFirstServer
        if (option.value || !SocialInteractionsScreen.available(session)) return
        add(TutorialToast(Kinds.OTHER_PLAYERS, "pause_menu/other_players", tr("tutorial.other_players.title"), ScreenText.tr(context, "tutorial.other_players.description", key(SocialInteractionsScreen.BINDING)), true, ToastSpec.tutorialDuration(multiplier)))
        option.set(true)
        guiRenderer.environment.profiles.gui.accessibility.joinedFirstServer = true
        GameOptionsManager.save()
    }

    private fun key(binding: ResourceLocation) = TextComponent(KeyDisplayNames.of(context, binding)).bold()

    /** The toast of a tutorial step (other/gaps-6 statement 42). */
    fun tutorial(kind: Tutorial.Toasts): TutorialToast {
        val toast = when (kind) {
            Tutorial.Toasts.MOVE -> TutorialToast(kind, "toast/movement_keys", ScreenText.tr(context, "tutorial.move.title", key(FORWARD), key(LEFT), key(BACK), key(RIGHT)), ScreenText.tr(context, "tutorial.move.description", key(JUMP)), true)
            Tutorial.Toasts.LOOK -> TutorialToast(kind, "toast/mouse", tr("tutorial.look.title"), tr("tutorial.look.description"), true)
            Tutorial.Toasts.FIND_TREE -> TutorialToast(kind, "toast/tree", tr("tutorial.find_tree.title"), tr("tutorial.find_tree.description"), false)
            Tutorial.Toasts.PUNCH_TREE -> TutorialToast(kind, "toast/tree", tr("tutorial.punch_tree.title"), ScreenText.tr(context, "tutorial.punch_tree.description", key(ATTACK)), true)
            Tutorial.Toasts.OPEN_INVENTORY -> TutorialToast(kind, "toast/recipe_book", tr("tutorial.open_inventory.title"), ScreenText.tr(context, "tutorial.open_inventory.description", key(INVENTORY)), false)
            Tutorial.Toasts.CRAFT_PLANKS -> TutorialToast(kind, "toast/wooden_planks", tr("tutorial.craft_planks.title"), tr("tutorial.craft_planks.description"), false)
        }
        add(toast)
        return toast
    }

    /** Slides out the toast of [kind]. */
    fun dismiss(kind: Kinds) {
        pending += {
            val toasts = visible.map { it.toast } + queue
            toasts.filterIsInstance<SystemToast>().filter { it.kind == kind }.forEach { it.dismissed = true }
            toasts.filterIsInstance<TutorialToast>().filter { it.kind == kind }.forEach { it.hide() }
        }
    }

    private fun enqueue(toast: Toast) {
        val kind = toast.kind
        if (kind != null) {
            val existing = (visible.map { it.toast } + queue).filterIsInstance<SystemToast>().find { it.kind == kind }
            if (existing != null && toast is SystemToast) {
                existing.replace(toast.title, toast.message)
                visible.find { it.toast === existing }?.animation?.let { it.visibleSince = System.currentTimeMillis() }
                return
            }
        }
        queue += toast
    }

    private fun icon(session: PlaySession, template: ItemStackTemplate): ItemStack? {
        val item = session.registries.item.getOrNull(template.item) ?: return null
        return ItemStackUtil.of(item, 1, session, template.components)
    }

    private fun stack(item: Int, count: Int): ItemStack? {
        val registry = context.session?.registries?.item ?: return null
        return registry.getOrNull(item)?.let { ItemStack(it, maxOf(1, count)) }
    }

    private fun station(display: RecipeDisplay) = when (display) {
        is ShapelessRecipeDisplay -> display.craftingStation
        is ShapedRecipeDisplay -> display.craftingStation
        is FurnaceRecipeDisplay -> display.craftingStation
        is StonecutterRecipeDisplay -> display.craftingStation
        is SmithingRecipeDisplay -> display.craftingStation
    }

    private fun result(display: RecipeDisplay) = when (display) {
        is ShapelessRecipeDisplay -> display.result
        is ShapedRecipeDisplay -> display.result
        is FurnaceRecipeDisplay -> display.result
        is StonecutterRecipeDisplay -> display.result
        is SmithingRecipeDisplay -> display.result
    }

    private fun slot(display: SlotDisplay): ItemStack? = when (display) {
        is ItemSlotDisplay -> stack(display.item, 1)
        is ItemStackSlotDisplay -> stack(display.stack.item, display.stack.count)
        is CompositeSlotDisplay -> display.options.firstOrNull()?.let { slot(it) }
        is WithRemainderSlotDisplay -> slot(display.ingredient)
        else -> null
    }

    private fun recipes(results: List<Pair<ItemStack?, ItemStack?>>) {
        val existing = (visible.map { it.toast } + queue).filterIsInstance<RecipeToast>().firstOrNull()
        if (existing != null) {
            existing.recipes += results
            visible.find { it.toast === existing }?.animation?.let { it.visibleSince = System.currentTimeMillis() }
            return
        }
        enqueue(RecipeToast(results.toMutableList()))
    }

    /** Toasts shown, sliding ones included, and toasts waiting for a free slot */
    val shown get() = visible.size
    val waiting get() = queue.size

    /** One frame of toast updates, drawn or not: animations and visible times advance, finished toasts free their slots, the queue fills free slots and the toast sounds play (ui/gaps C2). */
    fun update(now: Long = System.currentTimeMillis()) {
        while (true) pending.poll()?.invoke() ?: break
        var flipped: Visibility? = null
        val iterator = visible.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.animation.update(now) { entry.toast.wanted(it) }) flipped = entry.animation.state
            if (entry.animation.finished(now)) {
                for (slot in entry.slot until entry.slot + ToastSpec.slotsNeeded(entry.toast.height)) occupied[slot] = false
                iterator.remove()
            }
        }
        val placed = ToastSpec.place(queue, occupied) { it.height }
        for ((toast, slot) in placed) visible += Visible(toast, slot)
        val audio = context.rendering.audioPlayer ?: context.session?.world?.audio
        for (sound in ToastSpec.sounds(placed.map { it.first.sound }, flipped, IN, OUT)) audio?.play2D(sound)
        nowPlaying.update(now, if (nowPlaying.active) ToastSpec.duration(multiplier) else 0L, context.session?.world?.music?.instance != null)
    }

    override fun drawAsync() {
        if (visible.isNotEmpty() || queue.isNotEmpty() || pending.isNotEmpty() || nowPlaying.active) cacheUpToDate = false
        update()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val now = System.currentTimeMillis()
        if (!ToastSpec.drawn(guiRenderer.hud?.enabled != false)) return
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val portion = nowPlaying.portion(now)
        if (portion > 0.0f && ToastSpec.NowPlaying.toast(audio.musicToast, guiRenderer.gui.pauseMenu, true)) track()?.let {
            drawNowPlaying(ScreenCanvas(guiRenderer, offset, consumer, options), ToastSpec.NowPlaying.x(ToastSpec.NowPlaying.width(canvas.width(it)), portion), it)
        }
        for (entry in visible) {
            val toast = entry.toast
            val x = ToastSpec.x(canvas.width, toast.width, entry.animation.portion(now))
            toast.draw(canvas, x, ToastSpec.y(entry.slot, toast.height).toFloat(), now - entry.animation.visibleSince)
        }
    }

    private fun text(text: ChatComponent, spacing: Float, wrap: Int? = null) = TextElement(guiRenderer, text, background = null, properties = TextRenderProperties(charSpacing = CharSpacing(0.0f, spacing), shadow = false)).apply {
        if (wrap != null) prefMaxSize = Vec2f(wrap, 10000)
    }

    private fun lines(element: TextElement) = if (element.chatComponent.message.isEmpty()) 0 else element.info.lines.size

    private fun item(canvas: HudCanvas, stack: ItemStack?, x: Float, y: Float) {
        if (stack == null) return
        canvas.element(RawItemElement(guiRenderer, stack = stack, parent = null), x, y)
    }

    private fun colored(element: TextElement, color: Int) = element.apply { properties = properties.copy(fallbackColor = HudCanvas.argb(color)) }

    inner class AdvancementToast(val title: ChatComponent, val frame: AdvancementFrames, val icon: ItemStack?) : Toast() {
        override val width get() = ToastSpec.WIDTH
        override val height get() = ToastSpec.SLOT_HEIGHT
        override val sound get() = if (ToastSpec.Advancement.challenge(frame)) CHALLENGE else null
        private val color = ToastSpec.Advancement.color(frame)
        private val heading = ScreenText.tr(context, "advancements.toast.${frame.name.lowercase()}")
        private val wrapped = text(title, 1.0f, ToastSpec.Advancement.TITLE_WIDTH)

        override fun wanted(time: Long) = if (time < ToastSpec.duration(multiplier)) Visibility.SHOW else Visibility.HIDE

        override fun draw(canvas: HudCanvas, x: Float, y: Float, time: Long) {
            canvas.sprite(ScreenSprites[guiRenderer, "toast/advancement"], x, y, width.toFloat(), height.toFloat())
            val lines = lines(wrapped)
            if (lines == 1) {
                canvas.text(heading, x + 30, y + 7, color, shadow = false)
                canvas.text(title, x + 30, y + 18, HudCanvas.WHITE, shadow = false)
            } else if (time < 1500) {
                val alpha = ToastSpec.Advancement.headingAlpha(time)
                if (alpha > 0) canvas.text(heading, x + 30, y + 11, HudCanvas.alpha(alpha, color), shadow = false)
            } else {
                val alpha = ToastSpec.Advancement.titleAlpha(time)
                if (alpha > 0 && lines > 0) canvas.element(colored(wrapped, HudCanvas.WHITE), x + 30, y + ToastSpec.Advancement.titleTop(lines), alpha / 255.0f)
            }
            item(canvas, icon, x + 8, y + 8)
        }
    }

    inner class RecipeToast(val recipes: MutableList<Pair<ItemStack?, ItemStack?>>) : Toast() {
        override val width get() = ToastSpec.WIDTH
        override val height get() = ToastSpec.SLOT_HEIGHT

        override fun wanted(time: Long) = if (time < ToastSpec.duration(multiplier)) Visibility.SHOW else Visibility.HIDE

        override fun draw(canvas: HudCanvas, x: Float, y: Float, time: Long) {
            canvas.sprite(ScreenSprites[guiRenderer, "toast/recipe"], x, y, width.toFloat(), height.toFloat())
            canvas.text(ScreenText.tr(context, "recipe.toast.title"), x + 30, y + 7, ToastSpec.Recipe.TITLE, shadow = false)
            canvas.text(ScreenText.tr(context, "recipe.toast.description"), x + 30, y + 18, 0xFF000000.toInt(), shadow = false)
            if (recipes.isEmpty()) return
            val (station, result) = recipes[ToastSpec.Recipe.index(time, multiplier, recipes.size)]
            if (station != null) canvas.element(RawItemElement(guiRenderer, Vec2f(16 * 0.6f, 16 * 0.6f), station, null), x + 3 * 0.6f, y + 3 * 0.6f)
            item(canvas, result, x + 8, y + 8)
        }
    }

    enum class Kinds { NARRATOR, OTHER_PLAYERS, PACK_DOWNLOAD }

    inner class SystemToast(override val kind: Any?, title: ChatComponent, message: ChatComponent?, private val long: Boolean = false, private val duration: (() -> Long)? = null) : Toast() {
        var dismissed = false
        var title = title
            private set
        var message = message
            private set
        private var titleText = text(title, 4.0f, ToastSpec.System.WRAP)
        private var messageText = message?.let { text(it, 4.0f, ToastSpec.System.WRAP) }

        fun replace(title: ChatComponent, message: ChatComponent?) {
            this.title = title
            this.message = message
            titleText = text(title, 4.0f, ToastSpec.System.WRAP)
            messageText = message?.let { text(it, 4.0f, ToastSpec.System.WRAP) }
        }

        override val width get() = ToastSpec.System.width(maxOf(titleText.size.x.toInt(), messageText?.size?.x?.toInt() ?: 0))
        override val height get() = ToastSpec.System.height(maxOf(1, lines(titleText)), messageText?.let { lines(it) } ?: 0)

        override fun wanted(time: Long) = if (!dismissed && time < (duration?.invoke() ?: ToastSpec.duration(multiplier, long))) Visibility.SHOW else Visibility.HIDE

        override fun draw(canvas: HudCanvas, x: Float, y: Float, time: Long) {
            canvas.sprite(ScreenSprites[guiRenderer, "toast/system"], x, y, width.toFloat(), height.toFloat())
            val message = messageText
            canvas.element(colored(titleText, ToastSpec.System.TITLE), x + ToastSpec.System.X, y + ToastSpec.System.titleTop(message != null))
            if (message != null) canvas.element(colored(message, HudCanvas.WHITE), x + ToastSpec.System.X, y + ToastSpec.System.messageTop(maxOf(1, lines(titleText))))
        }
    }

    /** A tutorial toast (other/gaps-6 statements 44 to 47): untimed ones show until hidden, timed ones for [duration] ms. */
    inner class TutorialToast(override val kind: Any?, private val icon: String, title: ChatComponent, message: ChatComponent?, private val bar: Boolean, duration: Long? = null) : Toast(), Tutorial.Toast {
        private val titleText = text(title, 3.0f, ToastSpec.Tutorial.WRAP)
        private val messageText = message?.let { text(it, 3.0f, ToastSpec.Tutorial.WRAP) }
        private val bars = ToastSpec.Tutorial.Progress(duration)
        @Volatile
        private var hidden = false
        private val lines get() = lines(titleText) + (messageText?.let { lines(it) } ?: 0)

        override var progress: Float
            get() = bars.progress
            set(value) {
                bars.progress = value
            }

        override fun hide() {
            hidden = true
        }

        override val width get() = ToastSpec.WIDTH
        override val height get() = ToastSpec.Tutorial.height(lines)

        override fun wanted(time: Long) = if (bars.update(time) && !hidden) Visibility.SHOW else Visibility.HIDE

        override fun draw(canvas: HudCanvas, x: Float, y: Float, time: Long) {
            val height = height
            canvas.sprite(ScreenSprites[guiRenderer, "toast/tutorial"], x, y, width.toFloat(), height.toFloat())
            canvas.sprite(ScreenSprites[guiRenderer, icon], x + ToastSpec.Tutorial.ICON_X, y + ToastSpec.Tutorial.ICON_X, ToastSpec.Tutorial.ICON.toFloat(), ToastSpec.Tutorial.ICON.toFloat())
            val top = y + ToastSpec.Tutorial.textTop(lines)
            canvas.element(colored(titleText, ToastSpec.Tutorial.TITLE), x + ToastSpec.Tutorial.TEXT_X, top)
            messageText?.let { canvas.element(colored(it, ToastSpec.Tutorial.TEXT), x + ToastSpec.Tutorial.TEXT_X, top + ToastSpec.Tutorial.LINE * lines(titleText)) }
            if (!bar) return
            val barY = y + ToastSpec.Tutorial.barY(height)
            canvas.fill(x + 3, barY, x + 157, barY + 1, HudCanvas.WHITE)
            canvas.fill(x + 3, barY, x + ToastSpec.Tutorial.barEnd(bars.smoothed), barY + 1, ToastSpec.Tutorial.barColor(bars.progress, bars.smoothed))
        }
    }

    companion object : HUDBuilder<LayoutedGUIElement<ToastsElement>> {
        override val identifier = libreblock("toasts")
        private val FORWARD = libreblock("move_forward")
        private val LEFT = libreblock("move_left")
        private val BACK = libreblock("move_backwards")
        private val RIGHT = libreblock("move_right")
        private val JUMP = libreblock("move_jump")
        private val ATTACK = libreblock("attack")
        private val INVENTORY = libreblock("local_inventory")
        private val IN = minecraft("ui.toast.in")
        private val OUT = minecraft("ui.toast.out")
        private val CHALLENGE = minecraft("ui.toast.challenge_complete")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<ToastsElement> {
            return LayoutedGUIElement(ToastsElement(guiRenderer))
        }
    }
}
