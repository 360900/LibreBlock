package de.bixilon.kutil.concurrent.worker.tree

import de.bixilon.kutil.concurrent.worker.WorkerExecutor

class TaskTreeBuilder {
    private var tasks: MutableList<TreeTask> = ArrayList()


    operator fun plusAssign(task: TreeTask) {
        tasks += task
    }

    operator fun plusAssign(runnable: WorkerExecutor) {
        this += TreeTask(executor = runnable)
    }

    operator fun minusAssign(task: TreeTask) {
        assert(tasks.remove(task)) { "No such task: $task" }
    }

    operator fun minusAssign(identifier: Any) {
        assert(tasks.removeIf { it.identifier == identifier }) { "No such task: $identifier" }
    }

    private fun List<TreeTask>.buildLookup(): Map<Any, TaskNodeBuilder> {
        val lookup: HashMap<Any, TaskNodeBuilder> = HashMap()

        for (task in this) {
            if (task.identifier == null) continue

            val node = TaskNodeBuilder(task.priority, task.executor)
            lookup.put(task.identifier, node)?.let { throw IllegalStateException("Duplicated task identifier: ${task.identifier}") }
        }

        return lookup
    }

    private fun List<TreeTask>.mapDependencies(lookup: Map<Any, TaskNodeBuilder>): MutableList<TaskNodeBuilder> {
        val builders: MutableList<TaskNodeBuilder> = ArrayList(this.size)

        for (task in this) {
            val builder = lookup[task.identifier] ?: TaskNodeBuilder(task.priority, task.executor)

            builders += builder

            for (identifier in task.dependencies) {
                val dependency = lookup[identifier] ?: throw IllegalStateException("Can not find dependency $identifier of task ${task.identifier}")

                builder.children += dependency
                dependency.parents += builder
            }
        }

        return builders
    }

    fun build(): TaskTree {
        val lookup = this.tasks.buildLookup()
        val builders = this.tasks.mapDependencies(lookup)

        val root: MutableList<TaskNodeBuilder> = ArrayList()

        for (builder in builders) {
            if (builder.parents.isEmpty()) {
                root += builder
            }
        }

        root.forEach { it.buildChildren() }
        root.forEach { it.updateParents() }
        val children = root.sorted().map { it.build() }.toMutableList()

        return TaskTree(children, this.tasks.size)
    }
}
