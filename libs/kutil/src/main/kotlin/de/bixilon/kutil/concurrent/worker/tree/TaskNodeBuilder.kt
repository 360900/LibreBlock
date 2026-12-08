package de.bixilon.kutil.concurrent.worker.tree

import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.worker.WorkerExecutor

class TaskNodeBuilder(
    val priority: Int = ThreadPool.Priorities.NORMAL,
    val executor: WorkerExecutor,
) : Comparable<TaskNodeBuilder> {
    val parents: MutableList<TaskNodeBuilder> = ArrayList()
    val children: MutableList<TaskNodeBuilder> = ArrayList()


    private var node: TaskNode? = null
    private var mapped = false

    fun build() = this.node!!

    fun buildChildren(): TaskNode {
        this.node?.let { return it }

        children.sort()

        val children = children.map { it.buildChildren() }.toMutableList()

        val node = TaskNode(children, executor)
        this.node = node

        return node
    }

    fun updateParents() {
        if (mapped) return
        val node = this.node!!

        parents.sort()

        val parents = parents.map { it.node }.toMutableList()
        TaskNode.PARENTS[node] = parents

        mapped = true

        for (child in children) {
            child.updateParents()
        }
    }


    override fun compareTo(other: TaskNodeBuilder) = other.priority.compareTo(priority)
}
