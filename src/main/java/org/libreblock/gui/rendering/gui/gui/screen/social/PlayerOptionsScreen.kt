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
import org.libreblock.data.chat.message.ClientChatMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialList
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.TooltipButtonElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.util.system.SystemUtil
import kotlin.math.atan

/** Friend, mute and report actions for one player. */
class PlayerOptionsScreen(guiRenderer: GUIRenderer, private val entry: SocialList.Entry, private val changed: () -> Unit) : SpecScreen(guiRenderer) {
    private val session = context.requireSession()
    private val social = session.social
    val portrait = add(Portrait(guiRenderer))
    private val face = add(SocialEntryElement.Face(guiRenderer, entry))
    val name = add(TooltipButtonElement(guiRenderer, entry.name, text("chat.copy")) { SystemUtil.api?.setClipboard(entry.name) }.apply {
        narrationTitle = { WidgetNarration.buttonTitle(it, it.tr("gui.friends.my_profile_name.narration", entry.name)) }
    })
    val status = add(TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.LEFT)))
    val friendAction = add(TooltipButtonElement(guiRenderer, text("gui.player_options.send_request"), null) {}.apply {
        disabled = true
        narrationTitle = { it.tr("gui.friends.narration.button.send_request", entry.name) }
    })
    val mute = add(TooltipButtonElement(guiRenderer, text(if (social.manager.isMuted(entry.uuid)) "gui.player_options.unmute" else "gui.player_options.mute"), null) { toggleMute() })
    val report = add(TooltipButtonElement(guiRenderer, text("gui.player_options.report"), text("gui.player_options.report.tooltip.disabled")) {}.apply { disabled = true })
    val done = add(ButtonElement(guiRenderer, text("gui.done")) { guiRenderer.gui.pop() })

    override val narrationTitle get() = text("gui.player_options.title").plain

    init {
        name.size = Vec2f(PROFILE_TEXT, BUTTON_HEIGHT)
        status.prefMaxSize = Vec2f(PROFILE_TEXT.toFloat(), -1.0f)
        for (button in listOf(friendAction, mute, report, done)) button.size = Vec2f(STACK_WIDTH, BUTTON_HEIGHT)
        update()
    }

    private fun text(key: String, vararg data: Any?): ChatComponent = session.language.forceTranslate(minecraft(key), *data)

    override fun tick() {
        super.tick()
        update()
    }

    private fun update() {
        val muted = social.manager.isMuted(entry.uuid)
        mute.textElement.text = text(if (muted) "gui.player_options.unmute" else "gui.player_options.mute")
        mute.tooltip = text(if (muted) "gui.player_options.unmute.tooltip" else "gui.player_options.mute.tooltip")
        val (presence, wrapper) = SocialList.status(entry, muted, social.isAccountBlocked(entry.uuid))
        status.text = if (wrapper == null) text(presence) else text(wrapper, text(presence))
    }

    private fun toggleMute() {
        val muted = social.manager.toggleMute(entry.uuid)
        val feedback = text(if (muted) "gui.player_options.mute.feedback" else "gui.player_options.unmute.feedback", entry.name)
        session.events.fire(ChatMessageEvent(session, ClientChatMessage(feedback, session.registries.messageType[DefaultMessageTypes.CHAT]!!)))
        context.narrator.say(NarratorChannels.SYSTEM_NOW, feedback.plain)
        update()
        changed()
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        this.position(portrait)?.let { portrait.onMouseMove(position - it, absolute) }
        return super.onMouseMove(position, absolute)
    }

    override fun layout(width: Int, height: Int) {
        val bodyLeft = ScreenSpec.frameX(width, PORTRAIT_WIDTH + SPACING + STACK_WIDTH)
        val contentTop = HEADER + TOP_MARGIN
        val bodyTop = contentTop + maxOf(0, (height - FOOTER - contentTop - PORTRAIT_HEIGHT) / 2)
        move(portrait, bodyLeft, bodyTop)
        val right = bodyLeft + PORTRAIT_WIDTH + SPACING
        val stackTop = bodyTop + (PORTRAIT_HEIGHT - STACK_HEIGHT) / 2
        move(face, right, stackTop)
        move(name, right + FACE_WIDTH + GAP, stackTop)
        move(status, right + FACE_WIDTH + GAP, stackTop + BUTTON_HEIGHT)
        var y = stackTop + PROFILE_HEIGHT + STACK_GAP
        for (button in listOf(friendAction, mute, report)) {
            move(button, right, y)
            y += BUTTON_HEIGHT + STACK_GAP
        }
        val footer = ScreenSpec.HeaderFooter(width, height, HEADER, FOOTER)
        move(done, footer.centerX(STACK_WIDTH), footer.footerButtonY)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = text("gui.player_options.title")
        canvas.text(title, ScreenSpec.frameX(width, canvas.width(title)), ScreenSpec.HeaderFooter(width, height, HEADER, FOOTER).titleY)
        ScreenBackground.tile(canvas, LanguageSettingsMenu.HEADER_IN_WORLD, 0, HEADER - SEPARATOR_HEIGHT, width, SEPARATOR_HEIGHT, ScreenSpec.MENU_TILE, tileHeight = SEPARATOR_HEIGHT)
        ScreenBackground.tile(canvas, LanguageSettingsMenu.FOOTER_IN_WORLD, 0, height - FOOTER, width, SEPARATOR_HEIGHT, ScreenSpec.MENU_TILE, tileHeight = SEPARATOR_HEIGHT)
    }

    override fun onClose() {
        portrait.unload()
        super.onClose()
    }

    /** The interactive player portrait. */
    inner class Portrait(guiRenderer: GUIRenderer) : Element(guiRenderer) {
        private var yaw = 0.0f
        private var pitch = 0.0f
        private var entity: RemotePlayerEntity? = null
        private var portrait: EntityPortrait? = null

        init {
            _size = Vec2f(PORTRAIT_WIDTH, PORTRAIT_HEIGHT)
            cacheEnabled = false
        }

        private fun entity(): RemotePlayerEntity {
            entity?.let { return it }
            val type = session.registries.entityType[PlayerEntity]!!
            val properties = session.tabList.exclusive { session.tabList.uuid[entry.uuid] }?.properties
            return RemotePlayerEntity(session, type, EntityData(session), rotation = EntityRotation.EMPTY, additional = PlayerAdditional(entry.name, properties = properties)).also {
                it._uuid = entry.uuid
                it.init()
                entity = it
            }
        }

        private fun portrait(): EntityPortrait? {
            portrait?.let { return it }
            val entities = context.renderer[EntitiesRenderer] ?: return null
            return EntityPortrait(entities, entity()).also { portrait = it }
        }

        override fun tick() {
            entity?.let { it.age++ }
        }

        override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
            val pose = follow(position.x - PORTRAIT_WIDTH / 2.0f, position.y - PORTRAIT_HEIGHT / 2.0f)
            yaw = pose.headYaw
            pitch = pose.headPitch
            return true
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val portrait = portrait() ?: return
            val pose = EntityPortrait.Pose(180.0f + yaw, yaw, pitch)
            val matrix = GuiPortrait.follow(0, 0, PORTRAIT_WIDTH, PORTRAIT_HEIGHT, SCALE, PLAYER_HEIGHT / 2.0f + OFFSET, -pitch)
            GuiPortrait.draw(portrait.quads(pose), matrix, 0, 0, PORTRAIT_WIDTH, PORTRAIT_HEIGHT, offset, 1.0f, consumer, options, tree = portrait.tree)
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        fun unload() {
            portrait?.unload()
            portrait = null
        }

        private fun follow(x: Float, y: Float): EntityPortrait.Pose {
            val a = atan(x * FOLLOW_SCALE)
            val b = atan(y * FOLLOW_SCALE)
            return EntityPortrait.Pose(180.0f + FOLLOW_ANGLE * a, FOLLOW_ANGLE * a, -FOLLOW_ANGLE * b)
        }
    }

    private companion object {
        const val HEADER = 21
        const val TOP_MARGIN = -2
        const val FOOTER = 33
        const val SEPARATOR_HEIGHT = 2
        const val PORTRAIT_WIDTH = 110
        const val PORTRAIT_HEIGHT = 160
        const val SPACING = 10
        const val STACK_WIDTH = 200
        const val STACK_GAP = 6
        const val FACE_WIDTH = 26
        const val GAP = 4
        const val PROFILE_TEXT = STACK_WIDTH - FACE_WIDTH - GAP
        const val BUTTON_HEIGHT = 20
        const val STATUS_HEIGHT = 9
        const val PROFILE_PADDING = 14
        val PROFILE_HEIGHT = maxOf(FACE_WIDTH, BUTTON_HEIGHT + STATUS_HEIGHT) + PROFILE_PADDING
        val STACK_HEIGHT = PROFILE_HEIGHT + STACK_GAP + 3 * (BUTTON_HEIGHT + STACK_GAP) - STACK_GAP
        const val SCALE = 72.0f
        const val PLAYER_HEIGHT = 1.8f
        const val OFFSET = 0.0625f
        const val FOLLOW_SCALE = 0.0025f
        const val FOLLOW_ANGLE = 20.0f
    }
}
