package eg.bemyears.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

data class HistoryItem(
    val name: String,
    val text: String,
    val time: Long
)

object HistoryStore {
    private const val PREFS_NAME = "history"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 20

    fun save(ctx: Context, name: String, text: String) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(KEY_ITEMS, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        val out = JSONArray()
        out.put(
            JSONObject()
                .put("name", name)
                .put("text", text)
                .put("time", System.currentTimeMillis())
        )
        for (i in 0 until min(arr.length(), MAX_ITEMS - 1)) {
            out.put(arr.getJSONObject(i))
        }
        prefs.edit().putString(KEY_ITEMS, out.toString()).apply()
    }

    fun load(ctx: Context): List<HistoryItem> {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(KEY_ITEMS, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        val items = ArrayList<HistoryItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            items.add(
                HistoryItem(
                    name = o.optString("name", "فويس نوت"),
                    text = o.optString("text", ""),
                    time = o.optLong("time", 0L)
                )
            )
        }
        return items
    }
}
