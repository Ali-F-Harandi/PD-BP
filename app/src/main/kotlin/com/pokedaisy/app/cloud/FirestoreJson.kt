package com.pokedaisy.app.cloud

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Firestore's REST documents are typed values (`{"integerValue": "3"}`, `{"timestampValue": "..."}`): to and from plain
 * Kotlin maps. Only the types CLOUD SYNC uses: string, integer, boolean, timestamp (as epoch ms in [Ts]), map, null.
 */
object FirestoreJson {
    /** A timestamp field: epoch milliseconds, kept apart from plain numbers so it's written back as a timestamp. */
    data class Ts(val millis: Long)

    fun value(v: Any?): JSONObject = when (v) {
        null -> JSONObject().put("nullValue", JSONObject.NULL)
        is String -> JSONObject().put("stringValue", v)
        is Boolean -> JSONObject().put("booleanValue", v)
        is Int, is Long -> JSONObject().put("integerValue", v.toString())
        is Ts -> JSONObject().put("timestampValue", Instant.ofEpochMilli(v.millis).toString())
        is Map<*, *> -> JSONObject().put("mapValue", JSONObject().put("fields", fields(v)))
        is List<*> -> JSONObject().put("arrayValue", JSONObject().put("values", org.json.JSONArray().also { a -> v.forEach { a.put(value(it)) } }))
        else -> error("not a Firestore value: ${v::class.simpleName}")
    }

    fun fields(m: Map<*, *>): JSONObject = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k as String, value(v)) } }

    fun read(v: JSONObject): Any? = when {
        v.has("stringValue") -> v.getString("stringValue")
        v.has("integerValue") -> v.getString("integerValue").toLong()
        v.has("booleanValue") -> v.getBoolean("booleanValue")
        v.has("doubleValue") -> v.getDouble("doubleValue")
        v.has("timestampValue") -> Ts(Instant.parse(v.getString("timestampValue")).toEpochMilli())
        v.has("mapValue") -> readFields(v.getJSONObject("mapValue").optJSONObject("fields"))
        v.has("arrayValue") -> v.getJSONObject("arrayValue").optJSONArray("values")?.let { a -> List(a.length()) { read(a.getJSONObject(it)) } } ?: emptyList<Any?>()
        else -> null
    }

    fun readFields(f: JSONObject?): Map<String, Any?> {
        if (f == null) return emptyMap()
        return f.keys().asSequence().associateWith { read(f.getJSONObject(it)) }
    }

    /** A REST document: its last path part, its fields and its updateTime (the precondition for the next write). */
    class Doc(val id: String, val fields: Map<String, Any?>, val updateTime: String?) {
        fun str(k: String) = fields[k] as? String
        fun long(k: String) = (fields[k] as? Long) ?: (fields[k] as? Double)?.toLong()
        fun int(k: String) = long(k)?.toInt()
        fun bool(k: String) = fields[k] as? Boolean
        fun time(k: String) = (fields[k] as? Ts)?.millis
        @Suppress("UNCHECKED_CAST")
        fun map(k: String) = fields[k] as? Map<String, Any?>
    }

    fun doc(o: JSONObject): Doc = Doc(
        id = o.optString("name").substringAfterLast('/'),
        fields = readFields(o.optJSONObject("fields")),
        updateTime = o.optString("updateTime").takeIf { it.isNotEmpty() },
    )

    fun docs(list: JSONObject): List<Doc> {
        val a = list.optJSONArray("documents") ?: return emptyList()
        return (0 until a.length()).map { doc(a.getJSONObject(it)) }
    }

    /** A `:runQuery` answer: one result per row, rows without a document skipped. */
    fun queryDocs(a: JSONArray): List<Doc> =
        (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("document")?.let(::doc) }

    /** One write of a `:commit`: [fields] set on [name] (only those, [mask]), with server-time [serverTime] fields. */
    fun write(
        name: String, fields: Map<String, Any?>, mask: Boolean = true, serverTime: List<String> = emptyList(),
        exists: Boolean? = null, updateTime: String? = null, delete: List<String> = emptyList(),
    ): JSONObject {
        val w = JSONObject().put("update", JSONObject().put("name", name).put("fields", fields(fields)))
        if (mask) w.put("updateMask", JSONObject().put("fieldPaths", JSONArray(fields.keys + delete)))
        if (serverTime.isNotEmpty()) {
            w.put("updateTransforms", JSONArray(serverTime.map {
                JSONObject().put("fieldPath", it).put("setToServerValue", "REQUEST_TIME")
            }))
        }
        when {
            updateTime != null -> w.put("currentDocument", JSONObject().put("updateTime", updateTime))
            exists != null -> w.put("currentDocument", JSONObject().put("exists", exists))
        }
        return w
    }
}
