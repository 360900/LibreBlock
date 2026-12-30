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

package org.libreblock.gui.rendering.system.base.texture

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.ShaderUniforms
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureArray
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.sprite
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import java.util.concurrent.Future

abstract class TextureManager {
    abstract val static: StaticTextureArray
    abstract val dynamic: DynamicTextureArray
    abstract val maps: DynamicTextureArray
    abstract val font: FontTextureArray

    @Volatile
    var atlases: TextureAtlasRegistry? = null

    /** The atlases made ahead of the next join, which texts take their sprites from while there are no [atlases]; not done while they are still to come, null when none will */
    @Volatile
    var early: () -> Future<EarlyAtlases>? = { null }

    /** The GUI atlas the widgets use, one of its own on the menus, where [atlases] are not built */
    @Volatile
    var gui: BuiltTextureAtlas? = null
    lateinit var debugTexture: Texture
        private set
    val debugTextureOrNull get() = if (this::debugTexture.isInitialized) debugTexture else null
    lateinit var whiteTexture: CodeTexturePart
        private set
    lateinit var skins: SkinManager
        private set
    val skinsOrNull get() = if (this::skins.isInitialized) skins else null

    /** The missing texture under its name. The first upload forgets the names, so each session's load that looks it up by name registers it again. */
    fun missing() = static.create(RenderConstants.DEBUG_TEXTURE_RESOURCE_LOCATION, loader = SpriteTextureLoader(TextureAtlasType.BLOCKS, MissingTexture.ID))

    fun loadDefaultTextures() {
        if (this::debugTexture.isInitialized) {
            throw IllegalStateException("Already initialized!")
        }
        debugTexture = missing()
        whiteTexture = CodeTexturePart(texture = static.create(libreblock("white").texture(), mipmaps = false), uvStart = Vec2f(0.0f, 0.0f), uvEnd = Vec2f(0.001f, 0.001f), size = Vec2i(16, 16))
    }

    /** Rule 42: a block or item model texture, from the items atlas, else the blocks atlas, else the missing texture. */
    fun model(file: ResourceLocation): Texture {
        val id = file.sprite()
        if (id == MissingTexture.ID) return debugTexture
        val atlases = atlases ?: return static.create(file)
        if (atlases.model(id) == null) return debugTexture
        return static.model(id)
    }

    fun initializeSkins(environment: RenderEnvironment) {
        val account = environment.account ?: return
        skins = SkinManager(this)
        skins.initialize(account)
    }

    fun use(shader: TextureShader, name: String = ShaderUniforms.TEXTURES) {
        static.use(shader, name)
        dynamic.use(shader, name)
        maps.use(shader, name)
        font.use(shader, name)
    }

    fun unuse(shader: TextureShader) {
        static.unuse(shader)
        dynamic.unuse(shader)
        maps.unuse(shader)
        font.unuse(shader)
    }

    fun reload() {
        dynamic.reload()
        maps.reload()
    }
}
