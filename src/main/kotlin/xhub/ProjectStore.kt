package xhub

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.io.File

/** 本地项目清单持久化：~/.config/xhub/projects.json */
object ProjectStore {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    val configDir = File(System.getProperty("user.home"), ".config/xhub")
    val file = File(configDir, "projects.json")

    fun load(): MutableList<Project> {
        if (!file.exists()) return SampleProjects.projects.toMutableList()
        return try {
            val arr = JsonParser.parseString(file.readText()).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val o = el.asJsonObject
                    Project(
                        id = o.get("id")?.asString ?: ("p-" + System.currentTimeMillis().toString(36)),
                        name = o.get("name")?.asString ?: "",
                        path = o.get("path")?.asString ?: "",
                        note = o.get("note")?.asString ?: "",
                    )
                }.getOrNull()
            }.filter { it.path.isNotBlank() }.toMutableList()
        } catch (t: Throwable) {
            mutableListOf()
        }
    }

    fun save(projects: List<Project>): Boolean {
        return try {
            configDir.mkdirs()
            file.writeText(gson.toJson(projects))
            true
        } catch (t: Throwable) {
            System.err.println("xhub: 保存项目清单失败: " + (t.message ?: ""))
            false
        }
    }
}
