package vn.zeeboard.ui

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Lịch sử clipboard: tối đa 20 mục, mục chưa ghim tự xoá sau 1 giờ. Chỉ lưu trong máy. */
class ClipStore(private val sp: SharedPreferences) {
    class Item(val text: String, val time: Long, var pinned: Boolean)

    private val ttl = 60 * 60 * 1000L
    private val max = 20

    private fun load(): MutableList<Item> {
        val s = sp.getString("clips", "[]") ?: "[]"
        val arr = try { JSONArray(s) } catch (e: Exception) { JSONArray() }
        val now = System.currentTimeMillis()
        val out = ArrayList<Item>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val it = Item(o.optString("t"), o.optLong("w"), o.optBoolean("p"))
            if (it.pinned || now - it.time < ttl) out.add(it)
        }
        return out
    }

    private fun save(list: List<Item>) {
        val arr = JSONArray()
        for (it in list) arr.put(JSONObject().put("t", it.text).put("w", it.time).put("p", it.pinned))
        sp.edit().putString("clips", arr.toString()).apply()
    }

    fun items(): List<Item> = load().sortedWith(compareByDescending<Item> { it.pinned }.thenByDescending { it.time })

    fun add(text: String) {
        if (text.isBlank()) return
        val list = load()
        val pinned = list.firstOrNull { it.text == text }?.pinned ?: false
        list.removeAll { it.text == text }
        list.add(0, Item(text, System.currentTimeMillis(), pinned))
        while (list.size > max) {
            val idx = list.indexOfLast { !it.pinned }
            if (idx < 0) break
            list.removeAt(idx)
        }
        save(list)
    }

    fun togglePin(item: Item) {
        val list = load()
        list.firstOrNull { it.text == item.text }?.let { it.pinned = !it.pinned }
        save(list)
    }

    fun clearUnpinned() = save(load().filter { it.pinned })
}
