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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.advancements.Advancement
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec.Visibility
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.modding.event.events.AdvancementsUpdateEvent
import org.libreblock.modding.event.events.SystemToastEvent
import org.libreblock.modding.event.events.RecipeNotificationEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.CompositeSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.FurnaceRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.RecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapedRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.SlotDisplay
import org.libreblock.protocol.protocol.buffers.play.SmithingRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.StonecutterRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.WithRemainderSlotDisplay
import org.libreblock.util.Initializable
import java.util.concurrent.ConcurrentLinkedQueue

/** Toasts at the top right (spec ui/screens statements 65 to 70). */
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
    private val advancements = HashMap<ResourceLocation, Advancement>()
    private val progress = HashMap<ResourceLocation, MutableMap<String, Long?>>()
    private val multiplier get() = guiRenderer.environment.profiles.gui.hud.notificationDisplayTime.toDouble()

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun postInit() {
        context.narrator.toast = { title, message -> add(SystemToast(Kinds.NARRATOR, tr(title), message.firstOrNull()?.let { tr(it) })) }
        val session = context.session ?: return
        tutorial(session)
        session.events.listen<AdvancementsUpdateEvent> { event -> pending += { update(event) } }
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

    /** The other players tutorial on the first server join (ui/social-accessibility 1.1). */
    private fun tutorial(session: PlaySession) {
        val accessibility = guiRenderer.environment.profiles.gui.accessibility
        if (accessibility.joinedFirstServer || !SocialInteractionsScreen.available(session)) return
        val key = context.environment.profiles.controls.bindings[SocialInteractionsScreen.BINDING]?.action?.values?.flatten()?.joinToString(" + ") { it.keyName } ?: "P"
        add(SystemToast(Kinds.OTHER_PLAYERS, tr("tutorial.other_players.title"), ScreenText.tr(context, "tutorial.other_players.description", key), duration = { ToastSpec.tutorialDuration(multiplier) }))
        accessibility.joinedFirstServer = true
    }

    /** Slides out the toast of [kind]. */
    fun dismiss(kind: Kinds) {
        pending += { (visible.map { it.toast } + queue).filterIsInstance<SystemToast>().filter { it.kind == kind }.forEach { it.dismissed = true } }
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

    private fun update(event: AdvancementsUpdateEvent) {
        if (event.reset) {
            advancements.clear()
            progress.clear()
        }
        for (id in event.removed) {
            advancements -= id
            progress -= id
        }
        advancements += event.added
        val done = HashSet<ResourceLocation>()
        for ((id, criteria) in event.progress) {
            val before = completed(id)
            progress.getOrPut(id) { HashMap() } += criteria
            if (!before && completed(id)) done += id
        }
        if (event.reset || !event.show) return
        for (id in done) {
            val display = advancements[id]?.display ?: continue
            if (!display.toast) continue
            enqueue(AdvancementToast(display.title, display.frame, stack(display.icon.item, display.icon.count)))
        }
    }

    private fun completed(id: ResourceLocation): Boolean {
        val requirements = advancements[id]?.requirements ?: return false
        val criteria = progress[id] ?: return false
        return requirements.isNotEmpty() && requirements.all { group -> group.any { criteria[it] != null } }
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

    private fun frame(now: Long) {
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
        val sounds = HashSet<ResourceLocation>()
        for ((toast, slot) in ToastSpec.place(queue, occupied) { it.height }) {
            visible += Visible(toast, slot)
            toast.sound?.let { sounds += it }
        }
        val audio = context.session?.world?.audio
        for (sound in sounds) audio?.play2D(sound)
        when (flipped) {
            Visibility.SHOW -> audio?.play2D(IN)
            Visibility.HIDE -> audio?.play2D(OUT)
            null -> Unit
        }
    }

    override fun drawAsync() {
        if (visible.isNotEmpty() || queue.isNotEmpty() || pending.isNotEmpty()) cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val now = System.currentTimeMillis()
        frame(now)
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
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
        override val sound get() = if (frame == AdvancementFrames.CHALLENGE) CHALLENGE else null
        private val color = if (frame == AdvancementFrames.CHALLENGE) ToastSpec.Advancement.CHALLENGE else ToastSpec.Advancement.OTHER
        private val heading = ScreenText.tr(context, "advancements.toast.${frame.name.lowercase()}")
        private val wrapped = text(title, 1.0f, ToastSpec.Advancement.TITLE_WIDTH)

        override fun wanted(time: Long) = if (time < ToastSpec.duration(multiplier)) Visibility.SHOW else Visibility.HIDE

        override fun draw(canvas: HudCanvas, x: Float, y: Float, time: Long) {
            canvas.sprite(ScreenSprites[guiRenderer, "toast/advancement"], x, y, width.toFloat(), height.toFloat())
            val lines = lines(wrapped)
            if (lines <= 1) {
                canvas.text(heading, x + 30, y + 7, color, shadow = false)
                canvas.text(title, x + 30, y + 18, HudCanvas.WHITE, shadow = false)
            } else if (time < 1500) {
                canvas.text(heading, x + 30, y + 11, HudCanvas.alpha(ToastSpec.Advancement.headingAlpha(time), color), shadow = false)
            } else {
                canvas.element(colored(wrapped, HudCanvas.WHITE), x + 30, y + ToastSpec.Advancement.titleTop(lines), ToastSpec.Advancement.titleAlpha(time) / 255.0f)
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

    enum class Kinds { NARRATOR, OTHER_PLAYERS }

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

    companion object : HUDBuilder<LayoutedGUIElement<ToastsElement>> {
        override val identifier = libreblock("toasts")
        private val IN = minecraft("ui.toast.in")
        private val OUT = minecraft("ui.toast.out")
        private val CHALLENGE = minecraft("ui.toast.challenge_complete")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<ToastsElement> {
            return LayoutedGUIElement(ToastsElement(guiRenderer))
        }
    }
}
