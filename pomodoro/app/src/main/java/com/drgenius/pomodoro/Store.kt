package com.drgenius.pomodoro

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Subject(val id: String, val name: String, val color: Int)
data class Session(val end: Long, val sec: Int, val subj: String)

object Store {
    val palette = intArrayOf(
        0xFFE9B949.toInt(), 0xFF2EC4B6.toInt(), 0xFFE76F51.toInt(), 0xFF8E7DFF.toInt(),
        0xFF5FA8FF.toInt(), 0xFFFF8FAB.toInt(), 0xFF7BD389.toInt()
    )

    private fun p(c: Context) = c.getSharedPreferences("pomo", Context.MODE_PRIVATE)

    fun focusMin(c: Context) = p(c).getInt("focus", 25)
    fun shortMin(c: Context) = p(c).getInt("short", 5)
    fun longMin(c: Context) = p(c).getInt("long", 15)
    fun goal(c: Context) = p(c).getInt("goal", 8)
    fun saveSettings(c: Context, f: Int, s: Int, l: Int, g: Int) {
        p(c).edit().putInt("focus", f).putInt("short", s).putInt("long", l).putInt("goal", g).apply()
    }

    fun phase(c: Context) = p(c).getInt("phase", 0)
    fun cycle(c: Context) = p(c).getInt("cycle", 0)
    fun running(c: Context) = p(c).getBoolean("running", false)
    fun endAt(c: Context) = p(c).getLong("endAt", 0L)
    fun remainingStored(c: Context) = p(c).getLong("rem", -1L)
    fun setState(c: Context, phase: Int, cycle: Int, running: Boolean, endAt: Long, rem: Long) {
        p(c).edit().putInt("phase", phase).putInt("cycle", cycle).putBoolean("running", running)
            .putLong("endAt", endAt).putLong("rem", rem).apply()
    }

    fun setSelected(c: Context, id: String) = p(c).edit().putString("sel", id).apply()

    fun subjects(c: Context): List<Subject> {
        val raw = p(c).getString("subjects", null)
        val out = ArrayList<Subject>()
        if (raw != null) {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Subject(o.getString("id"), o.getString("n"), o.getInt("c")))
            }
        }
        if (out.isEmpty()) {
            out.add(Subject("default", "مذاكرة عامة", palette[0]))
            saveSubjects(c, out)
        }
        return out
    }

    fun saveSubjects(c: Context, list: List<Subject>) {
        val a = JSONArray()
        for (s in list) a.put(JSONObject().put("id", s.id).put("n", s.name).put("c", s.color))
        p(c).edit().putString("subjects", a.toString()).apply()
    }

    fun selectedSubject(c: Context): Subject {
        val id = p(c).getString("sel", "") ?: ""
        val all = subjects(c)
        return all.firstOrNull { it.id == id } ?: all.first()
    }

    fun sessions(c: Context): List<Session> {
        val a = JSONArray(p(c).getString("sessions", "[]"))
        val out = ArrayList<Session>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(Session(o.getLong("e"), o.getInt("s"), o.getString("j")))
        }
        return out
    }

    fun addSession(c: Context, s: Session) {
        val a = JSONArray(p(c).getString("sessions", "[]"))
        a.put(JSONObject().put("e", s.end).put("s", s.sec).put("j", s.subj))
        p(c).edit().putString("sessions", a.toString()).apply()
    }
}
