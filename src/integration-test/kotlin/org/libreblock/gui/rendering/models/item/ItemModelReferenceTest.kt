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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kutil.json.JsonObject
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["models"])
class ItemModelReferenceTest {

    private fun json(text: String): JsonObject = text.byteInputStream().readJsonObject()

    @Suppress("UNCHECKED_CAST")
    private val ItemModelPrototype.layers get() = ItemModelPrototype::class.java.getDeclaredField("layers").apply { isAccessible = true }.get(this) as Array<Texture>

    fun `layer and particle references resolve through slots a child fills in`() {
        val textures = BakedModelTestUtil.createTextureManager()
        val parent = ItemModel.deserialize(null, json("""{"textures":{"layer0":"#base","layer1":"#overlay","particle":"#layer1"}}"""))
        val model = ItemModel.deserialize(parent, json("""{"textures":{"base":"item/stick","overlay":"#base2","base2":"item/apple"}}"""))

        val prototype = model.load(textures)!!
        val stick = textures.model(minecraft("item/stick").texture())
        val apple = textures.model(minecraft("item/apple").texture())

        assertEquals(prototype.layers.size, 2)
        assertSame(prototype.layers[0], stick)
        assertSame(prototype.layers[1], apple)
        assertSame(prototype.particle, apple)
    }

    fun `an unresolved reference gives the missing texture, not a texture named after the slot`() {
        val textures = BakedModelTestUtil.createTextureManager()
        val model = ItemModel.deserialize(null, json("""{"textures":{"layer0":"#base","layer1":"#nothing","particle":"#missing"}}"""))

        val prototype = model.load(textures)!!

        assertEquals(prototype.layers.size, 2)
        assertSame(prototype.layers[0], textures.debugTexture)
        assertSame(prototype.layers[1], textures.debugTexture)
        assertSame(prototype.particle, textures.debugTexture)
        assertNotSame(prototype.layers[0], textures.model(minecraft("base").texture()))
    }

    fun `direct layer textures still load in layer order`() {
        val textures = BakedModelTestUtil.createTextureManager()
        val model = ItemModel.deserialize(null, json("""{"textures":{"layer1":"item/apple","layer0":"item/stick"}}"""))

        val prototype = model.load(textures)!!
        val stick = textures.model(minecraft("item/stick").texture())

        assertSame(prototype.layers[0], stick)
        assertSame(prototype.layers[1], textures.model(minecraft("item/apple").texture()))
        assertSame(prototype.particle, stick)
    }
}
