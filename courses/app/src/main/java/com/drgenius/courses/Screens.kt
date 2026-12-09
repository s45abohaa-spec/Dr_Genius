package com.drgenius.courses

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType

@SuppressLint("HardwareIds")
fun Context.deviceId(): String = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

fun Context.logout() {
    Repo.auth.signOut()
    Vault.wipe(this)
    Store.clear(this)
    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
}

/** Sends the user to the right place: setup notice, login, student home, or teacher panel. */
class MainActivity : Base() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!App.configured) {
            page("Dr.Genius")
            note("التطبيق لسه محتاج يتربط بالسيرفر (Firebase).\n\nلو إنت المدرس: اتبع الخطوات اللي في ملف courses/README.md في الريبو، وبعدها نزّل النسخة الجديدة من التطبيق.", WHITE)
            return
        }
        val next = when {
            Repo.auth.currentUser == null -> AuthActivity::class.java
            Repo.isAdmin() -> AdminActivity::class.java
            else -> HomeActivity::class.java
        }
        startActivity(Intent(this, next))
        finish()
    }
}

class AuthActivity : Base() {
    private var registering = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page("Dr.Genius")
        render()
    }

    private fun render() {
        clear()
        add(tv(if (registering) "حساب جديد" else "تسجيل الدخول", 18f, GOLD, true), 4)
        val name = input("اسمك بالكامل")
        val phone = input("رقم الموبايل", InputType.TYPE_CLASS_PHONE)
        if (registering) {
            add(name)
            add(phone)
        }
        val email = input("الإيميل", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val pass = input("الباسورد", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        add(email)
        add(pass)
        add(button(if (registering) "إنشاء الحساب" else "دخول") {
            val e = email.text.toString().trim()
            val p = pass.text.toString()
            val n = name.text.toString().trim()
            val ph = phone.text.toString().trim()
            if (e.isEmpty() || p.isEmpty() || (registering && (n.isEmpty() || ph.isEmpty()))) {
                toast("املأ كل الخانات")
                return@button
            }
            val (box, _) = progress("لحظة…")
            job {
                try {
                    if (registering) Repo.register(n, ph, e, p, deviceId()) else Repo.login(e, p)
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                } finally {
                    box.dismiss()
                }
            }
        }, 18)
        if (registering) note("تنبيه: الحساب بيتربط بالموبايل ده بس. لو غيّرت موبايلك كلّم المدرس.")
        add(button(if (registering) "عندي حساب بالفعل" else "معنديش حساب؟ سجّل دلوقتي", false) {
            registering = !registering
            render()
        }, 12)
    }
}

/** Student home: my courses, locked courses, activation codes. */
class HomeActivity : Base() {
    private var me: Student? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page("كورساتي")
        barAction("خروج") { confirm("تسجيل خروج؟ الدروس المتنزّلة هتتمسح.") { logout() } }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun blocked(msg: String) {
        clear()
        note(msg, WHITE)
        add(button("تسجيل خروج", false) { logout() }, 18)
    }

    private fun refresh(): Unit = job {
        val (s, online) = Repo.me()
        if (s == null) {
            if (online) blocked("الحساب ده مش مكتمل. سجّل خروج واعمل حساب جديد، أو كلّم المدرس.")
            else blocked("افتح النت عشان نحمّل بياناتك أول مرة.")
            return@job
        }
        if (!s.active) {
            Vault.wipe(this)
            blocked("حسابك متوقف. كلّم المدرس عشان يفعّله.")
            return@job
        }
        val id = deviceId()
        if (s.deviceId.isEmpty()) {
            if (online) Repo.claimDevice(id)
        } else if (s.deviceId != id) {
            Vault.wipe(this)
            blocked("الحساب ده مربوط بموبايل تاني.\nلو غيّرت موبايلك، كلّم المدرس يفك الربط.")
            return@job
        }
        if (online) Store.markVerified(this)
        else if (Store.daysSinceVerified(this) > 7) {
            blocked("بقالك أكتر من أسبوع من غير نت.\nافتح النت دقيقة عشان نتأكد من اشتراكك وترجع تذاكر عادي.")
            return@job
        }
        Store.setWatermark(this, "${s.name} • ${s.phone}")
        Vault.prune(this, s.courses.keys)
        me = s
        val all = Repo.courses()
        clear()
        add(tv("أهلاً ${s.name} 👋", 17f, WHITE, true), 2)
        if (!online) note("إنت أوفلاين دلوقتي، تقدر تتفرج على الدروس المتنزّلة.")
        add(button("🔑 تفعيل كود") { redeem() }, 12)
        val mine = all.filter { s.courses.containsKey(it.id) }
        val locked = all.filter { !s.courses.containsKey(it.id) }
        if (mine.isNotEmpty()) add(tv("كورساتك", 15f, GOLD, true), 18)
        for (c in mine) card(c.title, c.description, "فتح ←") {
            startActivity(Intent(this, CourseActivity::class.java).putExtra("cid", c.id).putExtra("title", c.title))
        }
        if (all.isEmpty()) note("لسه مفيش كورسات.")
        if (locked.isNotEmpty()) add(tv("كورسات تانية", 15f, GOLD, true), 18)
        for (c in locked) card(c.title, c.description, "🔒 محتاج كود", MUTED) { redeem() }
    }

    private fun redeem() {
        val s = me ?: return
        askText("اكتب كود التفعيل", listOf("الكود")) { v ->
            val (box, _) = progress("بنفعّل الكود…")
            job {
                try {
                    Repo.redeem(v[0], s.courses)
                    toast("تم فتح الكورس ✅")
                    refresh()
                } finally {
                    box.dismiss()
                }
            }
        }
    }
}

/** A course's lessons for the student: download once, watch offline, progress marks. */
class CourseActivity : Base() {
    private var cid = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cid = intent.getStringExtra("cid") ?: ""
        page(intent.getStringExtra("title") ?: "")
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load(): Unit = job {
        val list = Repo.lessons(cid)
        clear()
        if (list.isEmpty()) note("لسه مفيش دروس في الكورس ده.")
        else {
            val done = list.count { Store.watched(this, it.id) }
            note("خلّصت $done من ${list.size} دروس")
        }
        list.forEachIndexed { i, l ->
            val saved = Vault.has(this, l)
            val badge = when {
                Store.watched(this, l.id) -> "✓ اتشاف"
                saved -> "▶ جاهز"
                else -> "⬇ ${mb(l.size)}"
            }
            card(
                "${i + 1}. ${l.title}",
                if (saved) "متنزّل على الموبايل، يشتغل من غير نت" else "اضغط للتنزيل والمشاهدة",
                badge,
                if (Store.watched(this, l.id)) TEAL else GOLD,
                onLong = if (saved) ({ confirm("تمسح الدرس ده من الموبايل؟ (تقدر تنزّله تاني)") { Vault.file(this, l).delete(); load() } }) else null,
            ) { openLesson(l) { load() } }
        }
    }
}

fun mb(bytes: Long) = if (bytes <= 0) "" else "%.0f MB".format(bytes / 1_048_576.0)
