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
package org.libreblock.gui.rendering.chunk.entities.renderer.structure

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.properties.StructureBlockModes
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.update.AbstractWorldUpdate
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.ChunkLocalBlockUpdate
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkDataUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkUnloadUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityGizmoRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeamDrawer
import org.libreblock.gui.rendering.chunk.markers.GizmoLogic
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextMeshBuilder
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.util.mesh.integrated.LineMeshBuilder
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder
import org.libreblock.modding.event.listener.CallbackEventListener
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.AbstractEventMaster
import java.util.concurrent.atomic.AtomicInteger

/** Structure block and test instance bounding boxes, invisible block cells, test beams and error markers. */
class StructureBoxRenderer(entity: BlockEntity, context: RenderContext) : MeshBlockEntityRenderer<BlockEntity>(entity, context) {
    private val widths = HashMap<String, Float>()
    private val revision = AtomicInteger()
    private var listener: CallbackEventListener<WorldUpdateEvent>? = null
    private var listening: AbstractEventMaster? = null

    override fun draw(system: BlockEntityRenderSystem) {
        val entity = entity
        if (entity is TestInstanceBlockBlockEntity) {
            entity.beamColor()?.let { BeamDrawer.draw(system, entity.position, BeamDrawer.BEACON, 0.0f, 2048.0f, 1.0f, 0.2f * BeamDrawer.radiusScale(context, entity.position), 0.25f * BeamDrawer.radiusScale(context, entity.position), it.argb, BlockEntityRenderLogic.beaconTime(system.gameTime, system.partial)) }
            drawErrors(entity)
        }
        if (!gameMaster()) return
        val box = box() ?: return
        val offset = context.camera.offset.offset
        val invisible = entity is StructureBlockEntity && entity.mode == StructureBlockModes.SAVE && entity.showAir
        if (invisible) listen() else forget()
        val key = Triple(box, offset, if (invisible) revision.get() else null)
        val mesh = mesh("box", key) {
            val builder = ScreenLineMeshBuilder(context)
            val origin = Vec3f(entity.position.x - offset.x, entity.position.y - offset.y, entity.position.z - offset.z)
            for (edge in BlockEntityRenderLogic.structureEdges(origin + box.first, origin + box.second)) {
                builder.addLine(edge.from, edge.to, 1.0f, color(edge.color))
            }
            if (invisible) cells(builder, origin, box)
            builder.bake()
        } ?: return
        context.system.reset(faceCulling = false)
        system.line.useGizmo(context, GizmoLogic.STROKE_WIDTH)
        mesh.draw()
    }

    private fun gameMaster() = gameMaster(context.requireSession().player)

    private fun box(): Pair<Vec3f, Vec3f>? = when (val entity = entity) {
        is StructureBlockEntity -> entity.box()?.let { Pair(Vec3f(it.x0, it.y0, it.z0), Vec3f(it.x1, it.y1, it.z1)) }
        is TestInstanceBlockBlockEntity -> entity.box()?.let { Pair(Vec3f(it.x, it.y, it.z), Vec3f(it.x + it.sizeX, it.y + it.sizeY, it.z + it.sizeZ)) }
        else -> null
    }

    /** The cell range of [box] relative to the block entity: lower corner inclusive, upper corner exclusive. */
    private fun cellRange(box: Pair<Vec3f, Vec3f>): Pair<BlockPosition, BlockPosition> = Pair(
        BlockPosition(minOf(box.first.x, box.second.x).toInt(), minOf(box.first.y, box.second.y).toInt(), minOf(box.first.z, box.second.z).toInt()),
        BlockPosition(maxOf(box.first.x, box.second.x).toInt(), maxOf(box.first.y, box.second.y).toInt(), maxOf(box.first.z, box.second.z).toInt()),
    )

    /** Rebuilds the cell markers whenever a block inside the box changes, instead of scanning the cells every frame. */
    private fun listen() {
        if (listener != null) return
        val events = context.requireSession().events
        listener = events.listen<WorldUpdateEvent> { if (touches(it.update)) revision.incrementAndGet() }
        listening = events
    }

    private fun forget() {
        listening?.unregister(listener ?: return)
        listener = null
        listening = null
    }

    private fun touches(update: AbstractWorldUpdate): Boolean {
        val (min, max) = cellRange(box() ?: return false)
        val origin = entity.position
        return when (update) {
            is SingleBlockUpdate -> inside(update.position - origin, min, max)
            is ChunkLocalBlockUpdate -> update.change.any { inside(BlockPosition.of(update.chunk.position, it.position) - origin, min, max) }
            is ChunkDataUpdate, is ChunkUnloadUpdate -> {
                val corner = BlockPosition.of(update.chunk.position, 0) - origin
                corner.x < max.x && corner.x + 16 > min.x && corner.z < max.z && corner.z + 16 > min.z
            }
            else -> false
        }
    }

    private fun inside(cell: BlockPosition, min: BlockPosition, max: BlockPosition) = cell.x >= min.x && cell.x < max.x && cell.y >= min.y && cell.y < max.y && cell.z >= min.z && cell.z < max.z

    private fun cells(builder: ScreenLineMeshBuilder, origin: Vec3f, box: Pair<Vec3f, Vec3f>) {
        val world = context.requireSession().world
        val (min, max) = cellRange(box)
        for (x in min.x until max.x) for (y in min.y until max.y) for (z in min.z until max.z) {
            val path = world[entity.position + BlockPosition(x, y, z)]?.block?.identifier?.path ?: "air"
            val color = BlockEntityRenderLogic.structureCellColor(path) ?: continue
            val inflation = BlockEntityRenderLogic.structureCellInflation(path)
            val cell = origin + Vec3f(x, y, z)
            for (edge in BlockEntityRenderLogic.structureEdges(cell + (0.45f - inflation), cell + (0.55f + inflation))) {
                builder.addLine(edge.from, edge.to, 1.0f, color(color))
            }
        }
    }

    override fun unload() {
        forget()
        super.unload()
    }

    private fun drawErrors(entity: TestInstanceBlockBlockEntity) {
        if (entity.errors.isEmpty()) return
        val offset = context.camera.offset.offset
        val mesh = mesh("errors", Pair(entity.errors.map { it.position.toList() }, offset)) {
            val builder = LineMeshBuilder(context)
            for (error in entity.errors) builder.drawLazyAABB(errorBox(error.position), ERROR_COLOR)
            builder.bake()
        } ?: return
        val gizmos = context.renderer[BlockEntityGizmoRenderer] ?: return
        gizmos.submit(mesh)
        for ((index, error) in entity.errors.withIndex()) {
            val text = error.text ?: continue
            val slot = "error-text-$index"
            val label = mesh(slot, Pair(text, context.fontRevision)) {
                val builder = BillboardTextMeshBuilder(context)
                widths[slot] = ChatComponentRenderer.render3d(context, BillboardTextFeature.PROPERTIES, BillboardTextFeature.MAX_SIZE, builder, text, null).size.x
                builder.bake()
            } ?: continue
            gizmos.text(label, labelPosition(error.position, offset), widths[slot] ?: 0.0f)
        }
    }

    private fun color(argb: Int) = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)

    companion object {
        private val ERROR_COLOR = RGBAColor(1.0f, 0.0f, 0.0f, 0.375f)
        private val ERROR_MARGIN = 0.02f.toDouble()

        /** The bounding box gate: game master blocks, or spectator by the local game mode rather than the player-list entry. */
        fun gameMaster(player: LocalPlayerEntity) = BlockEntityRenderLogic.structureBoxVisible(player.isLocalSpectator, player.abilities.infiniteMaterials, player.permissionLevel)

        fun errorBox(position: IntArray): AABB {
            val (x, y, z) = position
            return AABB(x - ERROR_MARGIN, y - ERROR_MARGIN, z - ERROR_MARGIN, x + 1 + ERROR_MARGIN, y + 1 + ERROR_MARGIN, z + 1 + ERROR_MARGIN)
        }

        /** The camera relative center of an error marker's text: the block's lower corner plus 0.5, 1.2, 0.5. */
        fun labelPosition(position: IntArray, offset: BlockPosition) = Vec3f((position[0] - offset.x) + 0.5f, (position[1] - offset.y) + 1.2f, (position[2] - offset.z) + 0.5f)
    }
}
