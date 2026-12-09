package com.drgenius.courses

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import com.google.firebase.storage.UploadTask

/** Teacher panel: courses list. */
class AdminActivity : Base(secure = false) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page("لوحة المدرس")
        barAction("خروج") { confirm("تسجيل خروج؟") { logout() } }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load(): Unit = job {
        val list = Repo.courses()
        clear()
        add(button("➕ كورس جديد") {
            askText("كورس جديد", listOf("اسم الكورس", "وصف قصير (اختياري)")) { v ->
                if (v[0].isEmpty()) return@askText
                job { Repo.addCourse(v[0], v[1]); load() }
            }
        }, 4)
        add(button("🔑 أكواد التفعيل", false) { startActivity(Intent(this, AdminCodesActivity::class.java)) })
        add(button("👥 الطلاب", false) { startActivity(Intent(this, AdminStudentsActivity::class.java)) })
        add(tv("الكورسات", 15f, GOLD, true), 18)
        if (list.isEmpty()) note("لسه مفيش كورسات. اعمل أول كورس من الزرار اللي فوق.")
        for (c in list) card(c.title, c.description, "إدارة ←", onLong = {
            choose(c.title, listOf("تعديل الاسم والوصف", "حذف الكورس بكل دروسه")) { i ->
                if (i == 0) askText("تعديل الكورس", listOf("اسم الكورس", "وصف قصير"), listOf(c.title, c.description)) { v ->
                    if (v[0].isNotEmpty()) job { Repo.editCourse(c.id, v[0], v[1]); load() }
                } else confirm("هتمسح \"${c.title}\" وكل الفيديوهات اللي فيه نهائياً. متأكد؟", "امسح") {
                    val (box, _) = progress("بنمسح…")
                    job { try { Repo.deleteCourse(c.id); load() } finally { box.dismiss() } }
                }
            }
        }) {
            startActivity(Intent(this, AdminCourseActivity::class.java).putExtra("cid", c.id).putExtra("title", c.title))
        }
        if (list.isNotEmpty()) note("اضغط ضغطة طويلة على أي كورس لتعديله أو حذفه.")
    }
}

/** Teacher: upload videos into a course, rename or delete lessons, preview them. */
class AdminCourseActivity : Base(secure = false) {
    private var cid = ""
    private var uploading: UploadTask? = null

    private val pick = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) askText("اسم الدرس", listOf("اسم الدرس"), listOf(fileName(uri))) { v ->
            if (v[0].isNotEmpty()) upload(uri, v[0])
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cid = intent.getStringExtra("cid") ?: ""
        page(intent.getStringExtra("title") ?: "")
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun fileName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0).substringBeforeLast('.')
        }
        return ""
    }

    private fun upload(uri: Uri, title: String) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val (task, finish) = Repo.upload(cid, uri, title)
        uploading = task
        val (box, set) = progress("جاري رفع الفيديو…\nسيب التطبيق مفتوح لحد ما يخلص.") { task.cancel() }
        task.addOnProgressListener(this) { s ->
            if (s.totalByteCount > 0) set("جاري رفع الفيديو… ${100 * s.bytesTransferred / s.totalByteCount}%\n${mb(s.bytesTransferred)} من ${mb(s.totalByteCount)}\nسيب التطبيق مفتوح لحد ما يخلص.")
        }
        job {
            try {
                finish()
                toast("اترفع ✅")
                load()
            } finally {
                box.dismiss()
                uploading = null
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    private fun load(): Unit = job {
        val list = Repo.lessons(cid)
        clear()
        add(button("⬆ رفع فيديو جديد") { pick.launch("video/*") }, 4)
        note("الفيديوهات بتتشاف بس جوه التطبيق للطلبة اللي معاهم الكورس، ومتشفّرة على موبايلاتهم.")
        if (list.isEmpty()) note("لسه مفيش دروس.")
        list.forEachIndexed { i, l ->
            card("${i + 1}. ${l.title}", mb(l.size), "▶", onLong = {
                choose(l.title, listOf("تغيير الاسم", "حذف الدرس")) { k ->
                    if (k == 0) askText("اسم الدرس", listOf("اسم الدرس"), listOf(l.title)) { v ->
                        if (v[0].isNotEmpty()) job { Repo.renameLesson(l, v[0]); load() }
                    } else confirm("تمسح \"${l.title}\" نهائياً؟", "امسح") {
                        job { Repo.deleteLesson(l); Vault.file(this, l).delete(); load() }
                    }
                }
            }) { openLesson(l) { } }
        }
        if (list.isNotEmpty()) note("اضغط على الدرس عشان تتفرج عليه، وضغطة طويلة لتغيير الاسم أو الحذف.")
    }

    override fun onDestroy() {
        uploading?.cancel()
        super.onDestroy()
    }
}

/** Teacher: create and share activation codes per course. */
class AdminCodesActivity : Base(secure = false) {
    private var courses: List<Course> = emptyList()
    private var names: Map<String, String> = emptyMap()
    private var current: Course? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page("أكواد التفعيل")
        job {
            courses = Repo.courses()
            names = Repo.students().associate { it.uid to "${it.name} (${it.phone})" }
            current = courses.firstOrNull()
            load()
        }
    }

    private fun share(codes: List<String>) {
        val c = current ?: return
        val text = "أكواد تفعيل كورس \"${c.title}\" على Dr.Genius:\n" + codes.joinToString("\n")
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "مشاركة الأكواد"))
    }

    private fun load() {
        val c = current
        clear()
        if (c == null) {
            note("اعمل كورس الأول من لوحة المدرس.")
            return
        }
        add(button("الكورس: ${c.title}  ▾", false) {
            choose("اختار الكورس", courses.map { it.title }) { i -> current = courses[i]; load() }
        }, 4)
        add(button("➕ توليد أكواد جديدة") {
            askText("كام كود؟", listOf("العدد (1 لـ 200)"), listOf("10"), InputType.TYPE_CLASS_NUMBER) { v ->
                val n = v[0].toIntOrNull()?.coerceIn(1, 200) ?: return@askText
                job {
                    val made = Repo.makeCodes(c.id, n)
                    load()
                    share(made)
                }
            }
        })
        job {
            val codes = Repo.codes(c.id)
            val free = codes.filter { !it.used }
            add(button("📤 مشاركة الأكواد المتاحة (${free.size})", false) {
                if (free.isEmpty()) toast("مفيش أكواد متاحة") else share(free.map { it.code })
            })
            note("كل كود بيفتح الكورس لطالب واحد بس. ضغطة طويلة على كود متاح عشان تمسحه.")
            for (k in codes) {
                if (k.used) card(k.code, "استخدمه: ${names[k.usedBy] ?: "طالب"}", "مستخدم", MUTED, null, null)
                else card(k.code, "متاح", "متاح", TEAL, onLong = {
                    confirm("تمسح الكود ${k.code}؟", "امسح") { job { Repo.deleteCode(k.code); load() } }
                }, onClick = null)
            }
        }
    }
}

/** Teacher: see students, suspend/activate, unlink phone, give or remove courses. */
class AdminStudentsActivity : Base(secure = false) {
    private var all: List<Student> = emptyList()
    private var courses: List<Course> = emptyList()
    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page("الطلاب")
        barAction("بحث") {
            askText("بحث", listOf("اسم أو موبايل أو إيميل"), listOf(query)) { v -> query = v[0]; render() }
        }
        load()
    }

    private fun load(): Unit = job {
        courses = Repo.courses()
        all = Repo.students().filter { !it.email.equals(BuildConfig.TEACHER_EMAIL, true) }
        render()
    }

    private fun render() {
        clear()
        val q = query.lowercase()
        val list = if (q.isEmpty()) all else all.filter {
            it.name.lowercase().contains(q) || it.phone.contains(q) || it.email.lowercase().contains(q)
        }
        note("عدد الطلاب: ${all.size}" + if (q.isNotEmpty()) " — نتيجة البحث: ${list.size}" else "")
        for (s in list) {
            val titles = courses.filter { s.courses.containsKey(it.id) }.joinToString("، ") { it.title }
            card(
                s.name,
                "${s.phone} • ${s.email}\n" + (if (titles.isEmpty()) "مفيش كورسات" else titles) +
                    (if (s.deviceId.isEmpty()) "\nمش مربوط بموبايل" else ""),
                if (s.active) "نشط" else "موقوف",
                if (s.active) TEAL else RED,
                null,
            ) { actions(s) }
        }
    }

    private fun actions(s: Student) {
        val items = listOf(
            if (s.active) "⛔ إيقاف الحساب" else "✅ تفعيل الحساب",
            "📱 فك ربط الموبايل (لو غيّر موبايله)",
            "➕ فتح كورس له",
            "➖ قفل كورس عنه",
        )
        choose(s.name, items) { i ->
            when (i) {
                0 -> job { Repo.setActive(s, !s.active); load() }
                1 -> confirm("تفك ربط ${s.name} بموبايله؟ أول موبايل يدخل منه بعد كده هيتربط.") {
                    job { Repo.resetDevice(s); toast("تم"); load() }
                }
                2 -> {
                    val opts = courses.filter { !s.courses.containsKey(it.id) }
                    if (opts.isEmpty()) toast("كل الكورسات مفتوحة له")
                    else choose("افتح له", opts.map { it.title }) { k -> job { Repo.grant(s, opts[k].id); load() } }
                }
                3 -> {
                    val opts = courses.filter { s.courses.containsKey(it.id) }
                    if (opts.isEmpty()) toast("مفيش كورسات مفتوحة له")
                    else choose("اقفل عنه", opts.map { it.title }) { k -> job { Repo.revoke(s, opts[k].id); load() } }
                }
            }
        }
    }
}
