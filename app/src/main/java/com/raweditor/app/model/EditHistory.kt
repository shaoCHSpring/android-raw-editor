package com.raweditor.app.model

/** 每次打开照片独立记录，只存参数快照。一次手势结束时才提交历史。 */
class EditHistory {
    private val past = ArrayDeque<EditParameters>()
    private val future = ArrayDeque<EditParameters>()
    private var grouping = false
    private var start: EditParameters? = null
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun snapshots(current: EditParameters) = past.toList()+current+future.reversed()
    val position get() = past.size
    fun jump(current: EditParameters,index:Int):EditParameters {
        end(current)
        val list=snapshots(current)
        if(index !in list.indices) return current
        past.clear(); future.clear()
        past.addAll(list.take(index))
        future.addAll(list.drop(index+1).reversed())
        return list[index]
    }

    fun begin() { grouping = true }

    fun record(before: EditParameters, after: EditParameters) {
        if (before == after) return
        if (grouping) {
            if (start == null) start = before
            return
        }
        if (past.size == 50) past.removeFirst()
        past.addLast(before)
        future.clear()
    }

    fun end(current: EditParameters) {
        grouping = false
        start?.let { record(it, current) }
        start = null
    }

    fun undo(current: EditParameters): EditParameters? {
        end(current)
        val previous = past.removeLastOrNull() ?: return null
        future.addLast(current)
        return previous
    }

    fun redo(current: EditParameters): EditParameters? {
        end(current)
        val next = future.removeLastOrNull() ?: return null
        past.addLast(current)
        return next
    }
}
