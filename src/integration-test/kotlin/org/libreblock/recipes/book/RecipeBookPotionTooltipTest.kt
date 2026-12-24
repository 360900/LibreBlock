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

package org.libreblock.recipes.book

import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookCanvas
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Recipe cards and search use the full item tooltip. */
@Test(groups = ["recipe_book"])
class RecipeBookPotionTooltipTest {
    private val session by lazy {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        IntegratedLanguage.load("en_us")
        createSession().apply { language = LanguageUtil.loadBuiltin(assets) }
    }

    private fun potion(item: String, potion: String, scale: Float? = null) = ItemStack(
        session.registries.item[minecraft(item)]!!,
        components = ItemComponents(added = listOfNotNull(
            minecraft("potion_contents") to mapOf("potion" to "minecraft:$potion", "custom_color" to null, "custom_effects" to emptyList<Any>(), "custom_name" to null),
            scale?.let { minecraft("potion_duration_scale") to it },
        ).toMap()),
    )

    fun `recipe tooltip carries potion name and effect lines`() {
        val lines = RecipeBookCanvas.lines(potion("potion", "swiftness"), session).map { it.message }
        assertEquals(lines[0], "Potion of Swiftness")
        assertEquals(lines[1], "Speed (03:00)")
        assertEquals(lines[2], "")
        assertEquals(lines[3], "When Applied:")
        assertEquals(lines[4], "+20% Movement Speed")
    }

    fun `recipe search lines include potion effects and duration scale`() {
        val lines = RecipeBookCanvas.lines(potion("lingering_potion", "long_poison", 0.25f), session).map { it.message }
        assertEquals(lines[0], "Lingering Potion of Poison")
        assertEquals(lines[1], "Poison (00:22)")
        assertEquals(lines.size, 2)
    }
}
