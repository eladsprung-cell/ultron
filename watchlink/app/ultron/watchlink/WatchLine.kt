package app.ultron.watchlink

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What the phone and the watch say to each other. Both apps are built from this one file. */
object WatchLine {
    /** The phone app announces this, so the watch finds the phone that has Ultron. */
    const val PHONE = "ultron_phone"
    const val PREFIX = "/ultron"
    const val HELLO = "$PREFIX/hello"
    const val SAY = "$PREFIX/say"
    const val ANSWER = "$PREFIX/answer"
    const val STOP = "$PREFIX/stop"
    const val STATE = "$PREFIX/state"
    /** Google allows 100 KB in a message. A watch is no place for more than this anyway. */
    const val MAX_TEXT = 1500
}

/**
 * From the watch. [id] is a new number for everything the user says. [sure] is true only when the watch has a screen
 * lock, is unlocked and is on the wrist. [question] and [option] answer a question: option -1 is no, 0 is yes.
 */
data class FromWatch(val id: Long, val text: String = "", val sure: Boolean = false, val question: Int = 0, val option: Int = NO) {
    fun bytes(): ByteArray = JSONObject().put("id", id).put("text", text).put("sure", sure).put("question", question).put("option", option).toString().toByteArray()

    companion object {
        const val NO = -1
        fun read(bytes: ByteArray?): FromWatch? = parse(bytes) { FromWatch(it.getLong("id"), it.optString("text").take(1000), it.optBoolean("sure"), it.optInt("question"), it.optInt("option", NO)) }
    }
}

enum class Phase { OFF, KIDS, READY, THINKING, ASKING, DONE }

/**
 * To the watch. [hidden] means that the words are only on the phone. [options] is empty for a yes or no question.
 * [aloud] asks the watch to read the text aloud.
 */
data class ToWatch(
    val id: Long,
    val phase: Phase,
    val text: String = "",
    val hebrew: Boolean = false,
    val question: Int = 0,
    val options: List<String> = emptyList(),
    val hidden: Boolean = false,
    val aloud: Boolean = false,
    val phoneLocked: Boolean = false,
) {
    fun bytes(): ByteArray = JSONObject().put("id", id).put("phase", phase.name).put("text", text.take(WatchLine.MAX_TEXT)).put("hebrew", hebrew).put("question", question)
        .put("options", JSONArray(options)).put("hidden", hidden).put("aloud", aloud).put("phoneLocked", phoneLocked).toString().toByteArray()

    companion object {
        fun read(bytes: ByteArray?): ToWatch? = parse(bytes) { json ->
            val phase = Phase.entries.find { it.name == json.getString("phase") } ?: return@parse null
            val options = json.optJSONArray("options") ?: JSONArray()
            ToWatch(json.getLong("id"), phase, json.optString("text"), json.optBoolean("hebrew"), json.optInt("question"), List(options.length(), options::getString), json.optBoolean("hidden"), json.optBoolean("aloud"), json.optBoolean("phoneLocked"))
        }
    }
}

private fun <T> parse(bytes: ByteArray?, read: (JSONObject) -> T?): T? = try { bytes?.let { read(JSONObject(String(it))) } } catch (_: JSONException) { null }
