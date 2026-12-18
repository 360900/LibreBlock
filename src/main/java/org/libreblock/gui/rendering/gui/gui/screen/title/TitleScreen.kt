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

package org.libreblock.gui.rendering.gui.gui.screen.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.data.accounts.AccountAccess
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsAndAttributionScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.IconButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Title
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.TransformedGuiConsumer
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.ModsPacksScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SelectWorldScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.copy
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.title.Panorama
import org.libreblock.gui.rendering.title.TitleSpec
import org.libreblock.protocol.versions.Versions
import java.time.LocalDate
import kotlin.random.asKotlinRandom

/**
 * The title screen.
 * LibreBlock keeps Mods & Packs in the Realms slot, which multiplayer bans do not disable, and its account and download labels.
 */
class TitleScreen(
    guiRenderer: GUIRenderer,
    account: Any,
    private val versionName: String,
    private val progress: AssetsProgress? = null,
    private val access: AccountAccess = AccountAccess.of(guiRenderer.context.environmentOrNull?.profiles?.account?.selected),
    private val clock: () -> Long = TitleSpec::millis,
) : SpecScreen(guiRenderer, Backgrounds.NONE) {
    override val narrationTitle get() = tr("narrator.screen.title").plain
    val singleplayer = add(TitleButtonElement(guiRenderer, tr("menu.singleplayer")) { SelectWorldScreen.open(guiRenderer) })
    val multiplayer = add(TitleButtonElement(guiRenderer, tr("menu.multiplayer")) { MultiplayerWarningScreen.openMultiplayer(guiRenderer) })
    val modsPacks = add(TitleButtonElement(guiRenderer, "menu.mods_packs".i18n()) { ModsPacksScreen.open(guiRenderer) })
    val friends = add(IconButtonElement(guiRenderer, "friends/friends", Title.FRIENDS_ICON, Title.FRIENDS_ICON, disabled = true, tooltip = tr("gui.friends.open.tooltip")) {}.apply { narrationTitle = { it.tr("gui.friends.open.narration") } })
    val language = add(IconButtonElement(guiRenderer, "icon/language", Title.SMALL_ICON, Title.SMALL_ICON, tooltip = tr("options.language.tooltip")) { guiRenderer.gui.push(LanguageSettingsMenu(guiRenderer)) }.apply { narrationTitle = { it.tr("options.language.narration") } })
    val accessibility = add(IconButtonElement(guiRenderer, "icon/accessibility", Title.SMALL_ICON, Title.SMALL_ICON, tooltip = tr("options.accessibility.tooltip")) { guiRenderer.gui.push(AccessibilityMenu(guiRenderer)) }.apply { narrationTitle = { it.tr("accessibility.onboarding.accessibility.button.narration") } })
    val options = add(TitleButtonElement(guiRenderer, tr("menu.options")) { guiRenderer.gui.push(OptionsMenu(guiRenderer)) }.apply { size = Vec2f(98, 20) })
    val quit = add(TitleButtonElement(guiRenderer, tr("menu.quit")) { ShutdownManager.shutdown() }.apply { size = Vec2f(98, 20) })
    val buttons = listOf(singleplayer, multiplayer, modsPacks, options, quit)
    private val icons: List<Element> = listOf(friends, language, accessibility)
    val copyright = add(Copyright())

    val accountLabel = TextElement(guiRenderer, account, background = null)
    val versionLabel = TextElement(guiRenderer, version(), background = null, properties = TEXT)
    val progressLabel = TextElement(guiRenderer, "", background = null)
    private val wordmark = Wordmark(guiRenderer)
    val titleLabel get() = wordmark.label
    private var accountHovered = false

    var splash: String? = null
        private set
    private var splashChosen = false
    private var splashRevision = -1
    private var fadeStart = -1L
    private var fading = false
    private var logoOpaque = false
    private var logoFades = true

    init {
        canPop = false
        accountLabel.parent = this
        versionLabel.parent = this
        progressLabel.parent = this
        wordmark.label.parent = this
        wordmark.outline.parent = this
    }

    override val animated get() = true

    override fun onOpen() {
        if (fadeNext) {
            fadeNext = false
            fading = true
            logoOpaque = logoOpaqueNext
            logoOpaqueNext = false
            logoFades = !afterOnboarding
            fadeStart = -1L
        } else {
            fading = false
            logoOpaque = false
            logoFades = true
        }
        Panorama.stopped = false
        relabel()
        super.onOpen()
    }

    private var labels = ScreenText.revision

    /** Statements 13 and 16: the labels follow the game language and the packs, read again when the screen shows and after each resource reload. */
    private fun relabel() {
        labels = ScreenText.revision
        for ((button, key) in listOf(singleplayer to "menu.singleplayer", multiplayer to "menu.multiplayer", options to "menu.options", quit to "menu.quit")) button.textElement.text = tr(key)
        versionLabel.text = version()
        cacheUpToDate = false
    }

    private fun version(): ChatComponent = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.version"), versionName)

    override fun drawBackground(canvas: HudCanvas) = ScreenBackground.panorama(canvas)

    private val booting get() = (context.bootProgress?.count ?: 0) > 0
    private val loading get() = (progress?.finished == false) || booting

    private val fraction
        get(): Float {
            val progress = progress
            return when {
                progress != null && !progress.finished -> progress.fraction
                booting -> context.bootProgress?.let { if (it.total == 0) 0.0f else (it.total - it.count).toFloat() / it.total } ?: 0.0f
                else -> 0.0f
            }
        }

    private var progressMessage: String? = null

    val accountOffset get() = Vec2f(2.0f, 2.0f)

    override val menuBlur get() = false

    /** Read at every layout and not in between. */
    private fun gateMultiplayer() {
        val tooltip = access.tooltip()
        multiplayer.disabled = tooltip != null
        multiplayer.tooltip = tooltip?.let { tr(it) }
    }

    override fun layout(width: Int, height: Int) {
        gateMultiplayer()
        val layout = Title.buttons(width, height)
        move(singleplayer, layout.first.x, layout.first.y)
        move(multiplayer, layout.second.x, layout.second.y)
        move(modsPacks, layout.realms!!.x, layout.realms.y)
        for ((index, icon) in icons.withIndex()) move(icon, layout.icons[index], layout.iconsY)
        move(options, layout.options.x, layout.options.y)
        move(quit, layout.quit.x, layout.quit.y)
        copyright.forceSilentApply()
        val corner = Title.copyright(width, height, copyright.size.x.toInt())
        move(copyright, corner.x, corner.y)
        if (!splashChosen) {
            splashChosen = true
            chooseSplash()
        }
    }

    private fun chooseSplash() {
        splashRevision = SplashTexts.revision
        splash = Title.splash(LocalDate.now(), loadSplashes(), context.environmentOrNull?.profiles?.account?.selected?.username, SPLASH_RANDOM)
        cacheUpToDate = false
    }

    private fun loadSplashes(): List<String> {
        val env = context.environmentOrNull
        val locale = env?.profiles?.session?.language ?: env?.profiles?.eros?.general?.language ?: LanguageUtil.FALLBACK_LANGUAGE
        return SplashTexts.lines(env?.assets ?: IntegratedAssets.DEFAULT, locale)
    }

    /** Widget alpha of the fade-in of the first title screen after startup loading on the monotonic [clock], held while the loading overlay hides it. */
    private fun alpha(): Float {
        if (!fading) return 1.0f
        if (guiRenderer.overlay?.hidesScreen == true) return 0.0f
        val now = clock()
        if (fadeStart < 0) fadeStart = now
        val elapsed = now - fadeStart
        if (elapsed > Title.FADE_MS) fading = false
        return Title.widgetAlpha(elapsed)
    }

    override fun tick() {
        super.tick()
        if (labels != ScreenText.revision) relabel()
        if (splashChosen && splashRevision != SplashTexts.revision) chooseSplash()
        val name = context.environmentOrNull?.profiles?.account?.selected?.username ?: "menu.no_account".i18n()
        if (accountLabel.text != name) {
            accountLabel.text = name
            cacheUpToDate = false
        }

        val progress = progress
        val message = when {
            progress != null && !progress.finished && progress.total == 0 -> IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.loading_assets"))
            progress != null && !progress.finished -> IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.loading_assets_count"), progress.done, progress.total)
            booting -> IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.loading"))
            else -> ChatComponent.EMPTY
        }
        if (message.message == progressMessage) return
        progressMessage = message.message
        progressLabel.text = message
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        if (inside(position, accountOffset, accountLabel.size)) return Pair(accountLabel, position - accountOffset)
        return super.getAt(position)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        val result = super.onMouseMove(position, absolute)
        val hovered = inside(position, accountOffset, accountLabel.size)
        if (hovered != accountHovered) {
            accountHovered = hovered
            guiRenderer.requestCursor(this, if (hovered) CursorShapes.HAND else null)
        }
        return result
    }

    override fun onMouseLeave(): Boolean {
        accountHovered = false
        guiRenderer.releaseCursor(this)
        return super.onMouseLeave()
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS && inside(position, accountOffset, accountLabel.size)) {
            AccountsScreen.open(guiRenderer)
            return true
        }
        return super.onMouseAction(position, button, action, count)
    }

    /** LibreBlock's own credits label: the game's translations of `title.credits` carry the publisher's copyright line. */
    val credits get() = IntegratedLanguage.LANGUAGE.forceTranslate(minecraft("title.credits"))

    inner class Copyright : Element(guiRenderer), NarratableWidget {
        private var hovered = false
        private var focused = false
        override val canFocus get() = true

        init {
            forceSilentApply()
        }

        override fun forceSilentApply() {
            _size = Vec2f(HudCanvas.width(guiRenderer, credits).toFloat(), 10.0f)
            cacheUpToDate = false
        }

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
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

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (button == MouseButtons.LEFT && action == MouseActions.PRESS) activate()
            return true
        }

        override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
            if (type == KeyChangeTypes.RELEASE) return false
            if (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_SPACE && key != KeyCodes.KEY_KP_ENTER) return false
            activate()
            return true
        }

        private fun activate() {
            WidgetSound.playClick(guiRenderer)
            guiRenderer.gui.push(CreditsAndAttributionScreen)
        }

        override fun narrate(output: NarrationOutput, focused: Boolean) =
            WidgetNarration.button(output, WidgetNarration.buttonTitle(output, credits.plain), true, focused)

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            val text = credits
            val width = canvas.width(text)
            canvas.text(text, 0.0f, 0.0f)
            if (hovered || focused) canvas.fill(0.0f, 9.0f, width.toFloat(), 10.0f, HudCanvas.WHITE)
        }
    }

    private fun inside(position: Vec2f, offset: Vec2f, size: Vec2f) = position.x >= offset.x && position.y >= offset.y && position.x <= offset.x + size.x && position.y <= offset.y + size.y

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val hidden = fading && guiRenderer.overlay?.hidesScreen == true
        val opacity = alpha()
        val alpha = TitleSpec.alphaFloor(opacity) / 255.0f
        val copyrightAlpha = TitleSpec.alphaCeil(opacity) / 255.0f
        for (entry in placed) entry.alpha = if (entry.element === copyright) copyrightAlpha else alpha
        super.forceRender(offset, consumer, options)
        val base = HudCanvas(guiRenderer, offset, consumer, options)
        val fadedOptions = if (alpha < 1.0f) options.copy(alpha = alpha) else options
        val canvas = HudCanvas(guiRenderer, offset, consumer, fadedOptions)
        val width = width
        val height = height
        val opaqueLogo = logoOpaque || !logoFades
        if (alpha > 0.0f || (opaqueLogo && !hidden)) {
            val brand = wordmark.draw(if (opaqueLogo) base else canvas, width, height)
            if (alpha > 0.0f) {
                drawSplash(offset, consumer, fadedOptions, brand)
                val version = Title.version(height)
                base.element(versionLabel, version.x.toFloat(), version.y.toFloat(), alpha)
            }
        }
        accountLabel.render(offset + accountOffset, consumer, options)
        if (!loading) return

        progressLabel.render(offset + Vec2f((width - progressLabel.size.x) / 2.0f, height * 0.36f), consumer, options)
        val left = (width - TitleButtonElement.WIDTH) / 2.0f
        val top = height * 0.36f + progressLabel.size.y + 4.0f
        canvas.fill(left, top, left + TitleButtonElement.WIDTH, top + 2.0f, 0x80000000.toInt())
        canvas.fill(left, top, left + TitleButtonElement.WIDTH * fraction, top + 2.0f, HudCanvas.WHITE)
    }

    private fun drawSplash(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, brand: Title.BrandLogo) {
        val splash = splash ?: return
        if (context.environmentOrNull?.profiles?.gui?.accessibility?.hideSplashTexts == true) return
        if (consumer !is CachedGuiVertexConsumer) return
        val text = TextElement(guiRenderer, ChatComponent.of(splash), background = null, properties = SPLASH)
        text.cacheEnabled = false
        val width = text.size.x.toInt()
        val scale = Title.splashScale(TitleSpec.millis(), width)
        val (x, y) = Title.splashAnchor(this.width, height, brand, width)
        val transformed = TransformedGuiConsumer(consumer, offset.x + x, offset.y + y, Title.SPLASH_ANGLE, scale)
        text.render(Vec2f(-width / 2, -8), transformed, options)
    }

    /** LibreBlock's pixel cube icon and outlined wordmark, drawn where the game draws its logo. */
    class Wordmark(guiRenderer: GUIRenderer) {
        private val gui = guiRenderer
        val label = TextElement(guiRenderer, Title.TITLE_TEXT, background = null, properties = TITLE)
        val outline = TextElement(guiRenderer, Title.TITLE_TEXT, background = null, properties = TITLE_OUTLINE)

        /** Draws above the title buttons, or with the icon's top at [top]. */
        fun draw(canvas: HudCanvas, width: Int, height: Int, top: Int? = null): Title.BrandLogo {
            var brand = Title.brandLogo(width, height, label.size.x.toInt())
            if (top != null) {
                val dy = top - brand.icon.y
                brand = brand.copy(icon = brand.icon.copy(y = top), text = brand.text.copy(y = brand.text.y + dy), baseline = brand.baseline + dy)
            }
            canvas.sprite(ScreenSprites[gui, ScreenSprites.LIBREBLOCK_PIXEL_ICON], brand.icon.x.toFloat(), brand.icon.y.toFloat(), brand.icon.width.toFloat(), brand.icon.height.toFloat())
            for (dx in -1..1) for (dy in -1..1) if (dx != 0 || dy != 0) canvas.element(outline, (brand.text.x + dx * brand.scale).toFloat(), (brand.text.y + dy * brand.scale).toFloat())
            canvas.element(label, brand.text.x.toFloat(), brand.text.y.toFloat())
            return brand
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<TitleScreen>> {
        private val SPLASH_RANDOM = java.util.Random().asKotlinRandom()

        /** Fades the next opened title screen in; set once the startup resource loading finished. */
        @Volatile
        var fadeNext = false

        /** Keeps the next title screen's logo opaque during its fade. */
        @Volatile
        var logoOpaqueNext = false

        /** The faded-in title screen follows the accessibility onboarding screen, so its logo stays opaque. */
        @Volatile
        var afterOnboarding = false
        private val TEXT = TextRenderProperties(charSpacing = CharSpacing.VERTICAL)
        private val TITLE = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, scale = Title.LOGO_SCALE.toFloat(), shadow = false)
        private val TITLE_OUTLINE = TITLE.copy(forcedColor = HudCanvas.argb(Title.LOGO_OUTLINE))
        private val SPLASH = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, fallbackColor = HudCanvas.argb(Title.SPLASH_COLOR))

        fun loadSplashes(assets: AssetsManager, locale: String = LanguageUtil.FALLBACK_LANGUAGE): List<String> {
            val normalized = locale.lowercase()
            val stream = assets.getOrNull(libreblock("texts/splashes/$normalized.txt"))
                ?: assets.getOrNull(libreblock("texts/splashes/${LanguageUtil.FALLBACK_LANGUAGE}.txt"))
                ?: return emptyList()
            return Title.splashLines(stream.bufferedReader().use { it.readText() })
        }

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<TitleScreen> {
            val environment = guiRenderer.environment
            return LayoutedGUIElement(
                TitleScreen(
                    guiRenderer,
                    account = environment.profiles.account.selected?.username ?: "menu.no_account".i18n(),
                    versionName = AssetsVersionProperties.latest?.name ?: Versions.AUTOMATIC.name,
                    progress = guiRenderer.context.assetsProgress,
                )
            )
        }
    }
}
