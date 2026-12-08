package my.studiojana.data

import org.json.JSONArray
import org.json.JSONObject

object Kind {
    const val VIDEO = "video"
    const val IMAGE = "image"
}

object Status {
    const val QUEUED = "queued"
    const val PROCESSING = "processing"
    const val DONE = "done"
    const val FAILED = "failed"
}

/** Satu hasil generate (video atau gambar) yang disimpan dalam app. */
data class MediaItem(
    val id: String,
    val kind: String,
    val status: String,
    val prompt: String,
    val createdAt: Long,
    val inputs: List<String> = emptyList(),
    val options: Map<String, String> = emptyMap(),
    val filePath: String? = null,
    val jobId: String? = null,
    val progress: String? = null,
    val error: String? = null,
) {
    val isActive: Boolean get() = status == Status.QUEUED || status == Status.PROCESSING
    val isVideo: Boolean get() = kind == Kind.VIDEO

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind)
        put("status", status)
        put("prompt", prompt)
        put("createdAt", createdAt)
        put("inputs", JSONArray(inputs))
        put("options", JSONObject(options))
        putOpt("filePath", filePath)
        putOpt("jobId", jobId)
        putOpt("progress", progress)
        putOpt("error", error)
    }

    companion object {
        fun fromJson(o: JSONObject): MediaItem {
            val ins = o.optJSONArray("inputs")
            val opts = o.optJSONObject("options")
            val optMap = mutableMapOf<String, String>()
            if (opts != null) {
                val keys = opts.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    optMap[k] = opts.optString(k)
                }
            }
            return MediaItem(
                id = o.getString("id"),
                kind = o.getString("kind"),
                status = o.getString("status"),
                prompt = o.optString("prompt"),
                createdAt = o.optLong("createdAt"),
                inputs = if (ins == null) emptyList() else List(ins.length()) { ins.getString(it) },
                options = optMap,
                filePath = o.strOrNull("filePath"),
                jobId = o.strOrNull("jobId"),
                progress = o.strOrNull("progress"),
                error = o.strOrNull("error"),
            )
        }

        private fun JSONObject.strOrNull(k: String): String? =
            if (has(k) && !isNull(k)) getString(k) else null
    }
}
