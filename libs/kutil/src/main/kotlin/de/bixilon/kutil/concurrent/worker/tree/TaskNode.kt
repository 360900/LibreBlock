package de.bixilon.kutil.concurrent.worker.tree

import de.bixilon.kutil.concurrent.worker.WorkerExecutor

class TaskNode(
    /** Filled once the parents have their nodes */
    val parents: MutableList<TaskNode>,
    val children: MutableList<TaskNode>,
    val executor: WorkerExecutor,
) {
    val size: Int = children.sumOf { it.size } + 1

    var started = false
}
