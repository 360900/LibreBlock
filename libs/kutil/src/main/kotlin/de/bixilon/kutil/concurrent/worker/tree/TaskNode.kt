package de.bixilon.kutil.concurrent.worker.tree

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.concurrent.worker.WorkerExecutor
import de.bixilon.kutil.reflection.ReflectionUtil.field

class TaskNode(
    val children: MutableList<TaskNode>,
    val executor: WorkerExecutor,
) {
    val parents: MutableList<TaskNode> = unsafeNull()
    val size: Int = children.sumOf { it.size } + 1

    var started = false


    companion object {
        val PARENTS = TaskNode::parents.field
    }
}
