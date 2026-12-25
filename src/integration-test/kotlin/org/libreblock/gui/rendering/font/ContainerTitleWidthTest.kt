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

package org.libreblock.gui.rendering.font

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Titles of container screens are never clipped, so our own texts have to end before what is beside them. */
@Test(groups = ["font"])
class ContainerTitleWidthTest {

    /** All of our languages with their texts; what one lacks is English. */
    private fun languages(): Map<String, Map<String, String>> {
        fun texts(code: String) = IntegratedAssets.DEFAULTS.getOrNull(minecraft("lang/$code.json"))?.readJsonObject()?.mapValues { it.value.toString() }
        val english = texts("en_us")!!
        val languages = IntegratedAssets.DEFAULTS.languages().keys.mapNotNull { code -> texts(code)?.let { code to english + it } }.toMap()
        assertTrue(languages.size > 100, "only ${languages.size} languages")
        return languages
    }

    fun `the creative search title ends before the search field in every language`() {
        val fonts = fonts()
        val wide = languages().mapNotNull { (code, texts) -> texts.getValue("itemGroup.search").takeIf { TextLayout.width(it, fonts) > FIELD_X - TITLE_X - GAP }?.let { code to it } }
        assertEquals(wide, emptyList<Any>())
    }

    fun `the beacon headings do not run into each other in any language`() {
        val fonts = fonts()
        val wide = languages().filterValues { texts ->
            val (primary, secondary) = listOf("primary", "secondary").map { TextLayout.width(texts.getValue("block.minecraft.beacon.$it"), fonts) }
            (primary + secondary) / 2 >= BEACON_SECONDARY_X - BEACON_PRIMARY_X
        }
        assertEquals(wide.keys, emptySet<String>())
    }

    fun `the merchant title does not run into the trades heading in any language`() {
        val fonts = fonts()
        val wide = ArrayList<String>()
        for ((code, texts) in languages()) {
            val trades = TextLayout.width(texts.getValue("merchant.trades"), fonts)
            for ((key, name) in texts) {
                if (!key.startsWith("entity.minecraft.villager.")) continue
                for (level in 1..5) {
                    val title = texts.getValue("merchant.title").replace("%1\$s", name).replace("%2\$s", texts.getValue("merchant.level.$level")).replaceFirst("%s", name).replaceFirst("%s", texts.getValue("merchant.level.$level"))
                    if ((trades + TextLayout.width(title, fonts)) / 2 >= MERCHANT_TITLE_X - TRADES_X) wide += "$code: $title"
                }
            }
        }
        assertEquals(wide, emptyList<String>())
    }

    private fun fonts(): FontManager {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load(null)
        val session = SessionTestUtil.createSession()
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(session.version.packFormat)))
        assets += IntegratedAssets.DEFAULTS
        assets += MemoryAssetsManager().apply { push(minecraft("font/glyph_sizes.bin"), ByteArray(0)) }
        session::assets.forceSet(assets)

        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        return FontManager.create(context, SimpleLatch(0))
    }

    private companion object {
        const val TITLE_X = 8
        const val FIELD_X = 82

        /** The frame around the field */
        const val GAP = 2

        /** Centres of the headings */
        const val BEACON_PRIMARY_X = 62
        const val BEACON_SECONDARY_X = 169
        const val TRADES_X = 53
        const val MERCHANT_TITLE_X = 187
    }
}
