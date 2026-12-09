package com.drgenius.courses

import android.content.Context
import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.StreamDownloadTask
import com.google.firebase.storage.UploadTask
import kotlinx.coroutines.tasks.await
import java.io.File
import java.security.SecureRandom

data class Course(val id: String, val title: String, val description: String)
data class Lesson(val id: String, val courseId: String, val title: String, val path: String, val size: Long)
data class Student(
    val uid: String, val name: String, val phone: String, val email: String,
    val deviceId: String, val active: Boolean, val courses: Map<String, String>,
)
data class Code(val code: String, val courseId: String, val used: Boolean, val usedBy: String, val createdAt: Long)

object Repo {
    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()
    private val storage: FirebaseStorage get() = FirebaseStorage.getInstance()
    val uid: String get() = auth.currentUser?.uid ?: throw UserError("سجّل دخول الأول")

    fun isAdmin() = BuildConfig.TEACHER_EMAIL.isNotEmpty() &&
        auth.currentUser?.email?.equals(BuildConfig.TEACHER_EMAIL, ignoreCase = true) == true

    private fun course(d: DocumentSnapshot) = Course(d.id, d.getString("title") ?: "", d.getString("description") ?: "")

    @Suppress("UNCHECKED_CAST")
    private fun student(d: DocumentSnapshot) = Student(
        d.id, d.getString("name") ?: "", d.getString("phone") ?: "", d.getString("email") ?: "",
        d.getString("deviceId") ?: "", d.getBoolean("active") ?: false,
        (d.get("courses") as? Map<String, String>) ?: emptyMap(),
    )

    // ---------- students ----------

    suspend fun login(email: String, pass: String) {
        auth.signInWithEmailAndPassword(email, pass).await()
    }

    suspend fun register(name: String, phone: String, email: String, pass: String, deviceId: String) {
        if (email.equals(BuildConfig.TEACHER_EMAIL, ignoreCase = true)) throw UserError("الإيميل ده خاص بالمدرس")
        auth.createUserWithEmailAndPassword(email, pass).await()
        db.collection("users").document(uid).set(
            mapOf(
                "name" to name, "phone" to phone, "email" to email, "deviceId" to deviceId,
                "active" to true, "courses" to emptyMap<String, String>(), "createdAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    /** Reads my profile from the server; falls back to the offline copy. Second value = came from server. */
    suspend fun me(): Pair<Student?, Boolean> {
        val ref = db.collection("users").document(uid)
        return try {
            val d = ref.get(Source.SERVER).await()
            (if (d.exists()) student(d) else null) to true
        } catch (e: Exception) {
            val d = try { ref.get(Source.CACHE).await() } catch (e2: Exception) { null }
            (if (d != null && d.exists()) student(d) else null) to false
        }
    }

    suspend fun claimDevice(deviceId: String) {
        db.collection("users").document(uid).update("deviceId", deviceId).await()
    }

    suspend fun redeem(raw: String, owned: Map<String, String>): String {
        val code = raw.trim().uppercase().replace(" ", "").replace("-", "")
        if (code.isEmpty()) throw UserError("اكتب الكود")
        val ref = db.collection("codes").document(code)
        val snap = try { ref.get(Source.SERVER).await() } catch (e: Exception) {
            if (e is com.google.firebase.firestore.FirebaseFirestoreException &&
                e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) throw UserError("الكود ده مش صحيح") else throw e
        }
        if (!snap.exists()) throw UserError("الكود ده مش صحيح")
        if (snap.getBoolean("used") == true) throw UserError("الكود ده اتستخدم قبل كده")
        val cid = snap.getString("courseId") ?: throw UserError("الكود ده مش صحيح")
        if (owned.containsKey(cid)) throw UserError("الكورس ده مفتوح عندك بالفعل، احتفظ بالكود")
        val me = db.collection("users").document(uid)
        db.runBatch { b ->
            b.update(ref, mapOf("used" to true, "usedBy" to uid, "usedAt" to FieldValue.serverTimestamp()))
            b.update(me, mapOf("courses.$cid" to code, "lastCode" to code))
        }.await()
        return cid
    }

    // ---------- content ----------

    suspend fun courses(): List<Course> =
        db.collection("courses").orderBy("createdAt").get().await().documents.map { course(it) }

    suspend fun lessons(cid: String): List<Lesson> =
        db.collection("courses").document(cid).collection("lessons").orderBy("order").get().await().documents.map {
            Lesson(it.id, cid, it.getString("title") ?: "", it.getString("path") ?: "", it.getLong("size") ?: 0L)
        }

    /** Downloads a lesson straight into the encrypted vault. Plain video never touches the disk. */
    fun download(ctx: Context, l: Lesson): Pair<StreamDownloadTask, File> {
        val out = Vault.file(ctx, l)
        val tmp = File(out.path + ".part")
        val task = storage.reference.child(l.path).getStream { _, input ->
            input.use { Vault.encrypt(ctx, it, tmp) }
            if (!tmp.renameTo(out)) throw java.io.IOException("rename failed")
        }
        return task to tmp
    }

    // ---------- teacher ----------

    suspend fun addCourse(title: String, desc: String) {
        db.collection("courses").add(
            mapOf("title" to title, "description" to desc, "createdAt" to FieldValue.serverTimestamp())
        ).await()
    }

    suspend fun editCourse(cid: String, title: String, desc: String) {
        db.collection("courses").document(cid).update(mapOf("title" to title, "description" to desc)).await()
    }

    suspend fun deleteCourse(cid: String) {
        for (l in lessons(cid)) deleteLesson(l)
        db.collection("courses").document(cid).delete().await()
    }

    fun upload(cid: String, uri: Uri, title: String): Pair<UploadTask, suspend () -> Unit> {
        val ref = db.collection("courses").document(cid).collection("lessons").document()
        val path = "videos/$cid/${ref.id}"
        val task = storage.reference.child(path)
            .putFile(uri, StorageMetadata.Builder().setContentType("video/mp4").build())
        val finish: suspend () -> Unit = {
            val res = task.await()
            ref.set(
                mapOf("title" to title, "path" to path, "size" to res.totalByteCount, "order" to System.currentTimeMillis())
            ).await()
        }
        return task to finish
    }

    suspend fun renameLesson(l: Lesson, title: String) {
        db.collection("courses").document(l.courseId).collection("lessons").document(l.id).update("title", title).await()
    }

    suspend fun deleteLesson(l: Lesson) {
        try { storage.reference.child(l.path).delete().await() } catch (_: Exception) { }
        db.collection("courses").document(l.courseId).collection("lessons").document(l.id).delete().await()
    }

    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private val rnd = SecureRandom()

    suspend fun makeCodes(cid: String, count: Int): List<String> {
        val codes = List(count) { String(CharArray(10) { ALPHABET[rnd.nextInt(ALPHABET.length)] }) }
        db.runBatch { b ->
            for (c in codes) b.set(
                db.collection("codes").document(c),
                mapOf("courseId" to cid, "used" to false, "usedBy" to "", "createdAt" to FieldValue.serverTimestamp()),
            )
        }.await()
        return codes
    }

    suspend fun codes(cid: String): List<Code> =
        db.collection("codes").whereEqualTo("courseId", cid).get().await().documents.map {
            Code(
                it.id, cid, it.getBoolean("used") ?: false, it.getString("usedBy") ?: "",
                it.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
            )
        }.sortedByDescending { it.createdAt }

    suspend fun deleteCode(code: String) {
        db.collection("codes").document(code).delete().await()
    }

    suspend fun students(): List<Student> =
        db.collection("users").get().await().documents.map { student(it) }.sortedBy { it.name }

    suspend fun setActive(s: Student, active: Boolean) {
        db.collection("users").document(s.uid).update("active", active).await()
    }

    suspend fun resetDevice(s: Student) {
        db.collection("users").document(s.uid).update("deviceId", "").await()
    }

    suspend fun grant(s: Student, cid: String) {
        db.collection("users").document(s.uid).update("courses.$cid", "teacher").await()
    }

    suspend fun revoke(s: Student, cid: String) {
        db.collection("users").document(s.uid).update("courses.$cid", FieldValue.delete()).await()
    }
}

/** Small local settings: watch position, watched lessons, last online check, watermark text. */
object Store {
    private fun p(c: Context) = c.getSharedPreferences("drcourse", Context.MODE_PRIVATE)

    fun pos(c: Context, id: String) = p(c).getLong("pos_$id", 0L)
    fun setPos(c: Context, id: String, v: Long) = p(c).edit().putLong("pos_$id", v).apply()
    fun watched(c: Context, id: String) = p(c).getBoolean("done_$id", false)
    fun setWatched(c: Context, id: String) = p(c).edit().putBoolean("done_$id", true).apply()

    fun markVerified(c: Context) = p(c).edit().putLong("verified", System.currentTimeMillis()).apply()
    fun daysSinceVerified(c: Context): Long {
        val t = p(c).getLong("verified", 0L)
        return if (t == 0L) Long.MAX_VALUE else (System.currentTimeMillis() - t) / 86_400_000L
    }

    fun watermark(c: Context) = p(c).getString("wm", "") ?: ""
    fun setWatermark(c: Context, s: String) = p(c).edit().putString("wm", s).apply()

    fun clear(c: Context) = p(c).edit().clear().apply()
}
