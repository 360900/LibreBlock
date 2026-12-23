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

package org.libreblock.gui.rendering.entities.feature.block

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.time.DateUtil
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.entities.feature.OutlinedMeshFeature
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import kotlin.time.Duration

open class BlockFeature(
    renderer: EntityRenderer<*>,
    state: BlockState?,
    val scale: Vec3f = DEFAULT_SCALE,
) : MeshedFeature<Mesh>(renderer), OutlinedMeshFeature {
    private var matrix = MMat4f()
    var state: BlockState? = state
        set(value) {
            if (field == value) return
            field = value
            form = value?.let { BlockStateForms.form(it) }
            unload = true
        }

    /** The special form of [state], looked up when the state changes or its mesh is built and not on every draw. */
    private var form = state?.let { BlockStateForms.form(it) }

    /** When set, the full camera-relative matrix of the block model (spanning 0 to 1 on each axis), replacing the default placement. */
    @Volatile
    var transform: MMat4f? = null

    /** The position a moving block is tinted at and whose model seed chooses its weighted model parts. */
    var tintPosition: BlockPosition? = null
    var seedPosition: BlockPosition? = null

    /** When set, the light of the block model instead of the entity light, such as a falling block's own cell (rendering/entity-light-shadows A13). */
    var light: LightLevel? = null

    /** When set, the model is submitted only to the entity outline pass. */
    var outlineOnly = false

    /** When set, drawn with the moving block pipeline of its state, such as a falling block. */
    var moving = false

    private val model get() = state?.let { it.block.model ?: it.model }
    private val translucent get() = model?.translucent == true || !moving && state?.let(BlockStateForms::translucent) == true

    override val layer get() = if (translucent) EntityLayer.TranslucentBlocks else EntityLayer.Opaque
    override val run get() = if (translucent) 1 else 0

    /** The pipeline of the main draw, which the outline pass follows in face culling. */
    val settings get() = when {
        moving -> BlockEntityRenderLogic.pistonSettings(model)
        else -> ItemFeature.settings(translucent || form?.model?.blended == true, state?.let { BlockStateForms.culled(it, form) } == true)
    }

    private var christmas = false

    override fun update(delta: Duration) {
        super.update(delta)
        enqueueUnload()
        val state = this.state
        if (this.mesh == null) {
            createMesh(state ?: return)
        } else if (state != null && BlockStateForms.dated(state) && christmas != DateUtil.christmas) {
            createMesh(state)
        }
        updateMatrix()
    }

    private fun createMesh(state: BlockState) {
        val context = renderer.renderer.context
        val mesh = BlockMeshBuilder(context)
        val model = state.block.model ?: state.model
        christmas = DateUtil.christmas
        val form = BlockStateForms.form(state, christmas)
        this.form = form
        if (model == null && form == null && BlockStateForms.endCube(state) == null) return mesh.drop()

        val position = tintPosition
        val tint = if (position != null) {
            context.tints.getMovingBlockTint(state, position, context.session?.world?.biomes?.lookup(position))
        } else {
            context.tints.getStandaloneBlockTint(state)
        }

        val random = BlockStateForms.modelRandom(state, seedPosition)
        mesh.shaded = moving
        mesh.diffuse = !moving
        model?.render(mesh, state, tint, null, null, random)
        mesh.diffuse = true
        form?.let { it.model.emit(context.textures.static, it.matrix, mesh, shade = false) }

        this.mesh = mesh.bake()
    }

    private fun updateMatrix() {
        this.matrix.clearAssign()
        this.matrix.apply {
            scaleAssign(scale)
            translateXAssign(-0.5f); translateZAssign(-0.5f)
        }
        this.matrix = renderer.matrix * matrix
    }

    override fun draw(mesh: Mesh) {
        if (outlineOnly) return
        renderer.renderer.context.system.set(settings)
        draw(mesh, renderer.renderer.features.block.shader)
    }

    protected open fun draw(mesh: Mesh, shader: BlockShader) {
        var matrix = transform ?: matrix
        val state = state
        if (state != null && BlockStateForms.zOffset(state)) {
            val camera = renderer.renderer.context.camera
            val layer = MMat4f(CameraUtil.layering(1.0f, Vec3f(camera.view.view.eyePosition - camera.offset.offset)))
            matrix = layer * matrix
        }
        shader.use()
        shader.matrix = matrix.unsafe
        shader.tint = renderer.renderer.context.light.map.buffer[BlockStateForms.light(light ?: renderer.light, state).index]
        renderer.renderer.context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }
        shader.cutout = if (moving) BlockEntityRenderLogic.pistonCutout(model) else CUTOUT
        super.draw(mesh)
        shader.cutout = 0.0f
        if (state == null) return
        val cube = BlockStateForms.endCube(state) ?: return
        val system = BlockEntityRenderSystem.of(renderer.renderer.context).apply { load() }
        EndCubeRenderer.draw(system, system.endCube, (matrix * cube).unsafe, state.block.identifier.path == "end_gateway", RenderSettings.DEFAULT.copy(faceCulling = settings.faceCulling))
    }

    override fun drawOutline(shader: OutlineBlockShader) {
        val mesh = mesh?.takeIf { it.state == MeshStates.LOADED } ?: return
        val matrix = transform ?: matrix
        shader.matrix = matrix.unsafe
        renderer.renderer.context.system[RenderingCapabilities.FACE_CULLING] = settings.faceCulling
        mesh.draw()
        val cube = state?.let { BlockStateForms.endCube(it) } ?: return
        shader.matrix = (matrix * cube).unsafe
        BlockEntityRenderSystem.of(renderer.renderer.context).endCubeOutline.draw()
    }

    companion object {
        val DEFAULT_SCALE = Vec3f(0.99f)

        /** The alpha below which the entity and item pipelines discard. */
        private const val CUTOUT = 0.1f
    }
}
