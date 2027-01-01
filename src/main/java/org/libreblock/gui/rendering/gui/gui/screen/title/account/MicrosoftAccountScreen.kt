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

package org.libreblock.gui.rendering.gui.gui.screen.title.account

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.client.account.MicrosoftAccountFlow
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.language.OwnText
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException

class MicrosoftAccountScreen(
    guiRenderer: GUIRenderer,
    private val createFlow: (AccountProfile) -> MicrosoftAccountFlow = { MicrosoftAccountFlow(it) },
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val profile: AccountProfile = guiRenderer.context.environment.profiles.account
    private var flow: MicrosoftAccountFlow? = null
    private val description = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val code = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
    private val status = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val cancel = ButtonElement(guiRenderer, ScreenText.tr(context, "gui.cancel")) { cancel() }
    private var shownCode: String? = null
    private var shownStage: MicrosoftAccountFlow.Stage? = null
    private var completed = false

    init {
        this += TextElement(guiRenderer, "main.account.add.microsoft.screen_title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += description
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += code
        this += status
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += cancel
    }

    override fun onOpen() {
        super.onOpen()
        if (flow != null) return // back from a screen on top of this one: the code the player is typing in stays valid
        shownCode = null
        shownStage = null
        completed = false
        description.text = TextComponent("")
        code.text = TextComponent("")
        status.text = free(libreblock("main.account.add.microsoft.status.obtaining"))
        flow = createFlow(profile).also { it.start() }
    }

    override fun onClose() {
        flow?.cancel()
        flow = null
        super.onClose()
    }

    override fun tick() {
        super.tick()
        val flow = flow ?: return
        val code = flow.deviceCode
        if (code != null && shownCode != code.userCode) {
            shownCode = code.userCode
            description.text = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("main.account.add.microsoft.header"), code.verificationURI)
            this.code.text = TextComponent(code.userCode)
        }
        val stage = flow.stage
        if (stage != shownStage) {
            shownStage = stage
            when (stage) {
                MicrosoftAccountFlow.Stage.OBTAINING_CODE -> status.text = free(libreblock("main.account.add.microsoft.status.obtaining"))
                MicrosoftAccountFlow.Stage.WAITING -> status.text = free(libreblock("main.account.add.microsoft.status.waiting"))
                MicrosoftAccountFlow.Stage.LOGGING_IN -> status.text = free(libreblock("main.account.add.microsoft.status.logging_in"))
                MicrosoftAccountFlow.Stage.DONE -> status.text = free(libreblock("main.account.add.microsoft.status.success"))
                MicrosoftAccountFlow.Stage.ERROR -> {
                    val error = when (val cause = flow.error) {
                        is MinecraftAPIException -> cause.error?.errorMessage ?: cause.error?.error
                        else -> cause?.let(OwnText::of)?.text()?.message
                    } ?: free(libreblock("disconnect.unexpected")).message
                    status.text = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("main.account.add.microsoft.status.error"), error)
                }
                MicrosoftAccountFlow.Stage.IDLE -> Unit
            }
        }
        if (stage == MicrosoftAccountFlow.Stage.DONE && !completed) {
            completed = true
            guiRenderer.gui.pop()
        }
    }

    private fun cancel() {
        flow?.cancel()
        guiRenderer.gui.pop()
    }

    private fun free(key: ResourceLocation): ChatComponent = IntegratedLanguage.LANGUAGE.forceTranslate(key)

    companion object : GUIBuilder<LayoutedGUIElement<MicrosoftAccountScreen>> {
        private const val PREFERRED_WIDTH = 300.0f

        fun open(guiRenderer: GUIRenderer) {
            guiRenderer.gui.push(this)
        }

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(MicrosoftAccountScreen(guiRenderer))
    }
}
