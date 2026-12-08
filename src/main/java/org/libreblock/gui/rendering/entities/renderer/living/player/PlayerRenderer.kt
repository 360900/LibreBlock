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

package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.text.score.EntityScoreFeature
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.LivingEntityRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMeshBuilder
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureListener
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager.Companion.isReallyWide
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

open class PlayerRenderer<E : PlayerEntity>(renderer: EntitiesRenderer, entity: E) : LivingEntityRenderer<E>(renderer, entity), DynamicTextureListener {
    var model: PlayerModel? = null
    var skin: DynamicTexture? = null

    protected var unloadModel = false

    val score = EntityScoreFeature(this).register()

    init {
        entity.additional::properties.observe(this) { unloadModel = true }
    }

    private fun unloadModel() {
        val model = this.model ?: return
        this.model = null
        features -= model
        renderer.queue += { model.unload() }
        this.unloadModel = false
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        super.update(time, delta)
        if (unloadModel) unloadModel()
        if (this.model == null) {
            this.model = createModel()
            model?.register()
        }
    }

    private fun setSkin(): SkinModel? {
        val skin = renderer.context.textures.skins.getSkin(entity, fetch = false, async = true) ?: return null
        this.skin?.removeListener(this)
        if (skin.texture.state == DynamicTextureState.LOADED) {
            this.skin = skin.texture
            if (skin.model == SkinModel.WIDE && renderer.profile.features.player.detectSlim) return if (skin.isReallyWide()) SkinModel.WIDE else SkinModel.SLIM
            return skin.model
        } else {
            this.skin = skin.default
            skin.texture.addListener(this)
        }

        return skin.model
    }

    private fun createModel(): PlayerModel? {
        val skin = setSkin() ?: return null
        return createModel(skin)
    }

    protected open fun createModel(skin: SkinModel): PlayerModel? {
        val model = getModel(skin) ?: return null

        return PlayerModel(this, model, skin)
    }


    private fun getModel(skin: SkinModel): BakedSkeletalModel? {
        val name = when (skin) {
            SkinModel.WIDE -> WIDE
            SkinModel.SLIM -> SLIM
        }
        return renderer.context.models.skeletal[name]
    }

    override fun onDynamicTextureChange(texture: DynamicTexture): Boolean {
        if (texture.state != DynamicTextureState.LOADED) return false
        this.skin = texture
        return true
    }

    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)
        when (entity.pose) {
            Poses.SNEAKING -> matrix.apply { translateYAssign(SNEAKING_OFFSET) } // TODO: interpolate
            else -> Unit
        }
    }


    companion object : RegisteredEntityModelFactory<PlayerEntity>, Identified, SkeletalMeshBuilder {
        override val identifier get() = PlayerEntity.identifier
        val WIDE = minecraft("entities/player/wide").sModel()
        val SLIM = minecraft("entities/player/slim").sModel()
        val SKIN = minecraft("skin")

        private const val SNEAKING_OFFSET = -0.125f

        override fun create(renderer: EntitiesRenderer, entity: PlayerEntity) = PlayerRenderer(renderer, entity)
        override fun buildMesh(context: RenderContext) = PlayerModelMeshBuilder(context)

        override fun register(loader: ModelLoader) {
            val override = mapOf(SKIN to loader.context.textures.debugTexture) // disable textures, they all dynamic
            loader.skeletal.register(WIDE, override = override, mesh = this)
            loader.skeletal.register(SLIM, override = override, mesh = this)
        }
    }
}
