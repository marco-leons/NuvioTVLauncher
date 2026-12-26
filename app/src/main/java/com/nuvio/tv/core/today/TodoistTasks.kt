package com.nuvio.tv.core.today

import org.json.JSONObject
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class TodoistTask(val id: String, val title: String, val due: LocalDate?)

/** The tasks for today and the ones that are late, with the user's own key (Todoist › Settings › Integrations › Developer). */
@Singleton
class TodoistTasks @Inject constructor(private val http: TodayHttp) {
    suspend fun today(key: String): List<TodoistTask> = tasks(JSONObject(http.text("$API/filter?limit=100&query=" + "today | overdue".forUrl(), key)))

    suspend fun done(key: String, task: TodoistTask) = http.post("$API/${task.id.forUrl()}/close", key)

    companion object {
        private const val API = "https://api.todoist.com/api/v1/tasks"

        /** The latest ones first, as Todoist's own Today does. */
        internal fun tasks(answer: JSONObject): List<TodoistTask> {
            val found = answer.getJSONArray("results")
            return (0 until found.length()).map { found.getJSONObject(it) }.map { task ->
                val due = task.optJSONObject("due")?.optString("date")?.take(10)
                TodoistTask(task.getString("id"), task.optString("content"), due?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
            }.sortedBy { it.due ?: LocalDate.MAX }
        }
    }
}
