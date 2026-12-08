package de.bixilon.kutil.concurrent.worker.tree

class TaskTree(
    val children: MutableList<TaskNode>,
    val size: Int,
)
