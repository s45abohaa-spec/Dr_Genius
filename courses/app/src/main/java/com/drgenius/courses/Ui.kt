package com.drgenius.courses

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.storage.StorageException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

const val NAVY = 0xFF0D1B2A.toInt()
const val CARD = 0xFF1B2B3F.toInt()
const val GOLD = 0xFFE9B949.toInt()
const val TEAL = 0xFF2EC4B6.toInt()
const val RED = 0xFFFF6B6B.toInt()
const val MUTED = 0xFF9FB3C8.toInt()
const val WHITE = 0xFFFFFFFF.toInt()
const val W = -2
const val M = -1

class UserError(msg: String) : Exception(msg)

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

fun friendly(e: Throwable): String = when (e) {
    is UserError -> e.message ?: ""
    is FirebaseNetworkException -> "مفيش إنترنت، اتأكد من الاتصال وجرّب تاني"
    is FirebaseAuthWeakPasswordException -> "الباسورد لازم يكون 6 حروف أو أرقام على الأقل"
    is FirebaseAuthUserCollisionException -> "الإيميل ده متسجّل قبل كده، اعمل تسجيل دخول"
    is FirebaseAuthInvalidUserException -> "مفيش حساب بالإيميل ده"
    is FirebaseAuthInvalidCredentialsException -> "الإيميل أو الباسورد غلط"
    is FirebaseFirestoreException -> when (e.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "مش مسموح لك بالعملية دي"
        FirebaseFirestoreException.Code.UNAVAILABLE -> "مفيش إنترنت، اتأكد من الاتصال وجرّب تاني"
        else -> "حصلت مشكلة: ${e.code}"
    }
    is StorageException -> when (e.errorCode) {
        StorageException.ERROR_NOT_AUTHORIZED -> "مش مسموح لك تشوف الفيديو ده"
        StorageException.ERROR_OBJECT_NOT_FOUND -> "الفيديو مش موجود على السيرفر"
        StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> "النت ضعيف، جرّب تاني"
        StorageException.ERROR_CANCELED -> "اتلغى"
        else -> "حصلت مشكلة في التحميل"
    }
    else -> e.message ?: "حصلت مشكلة"
}

/** Base for every screen: dark, right-to-left and (by default) blocks screenshots and screen recording. */
open class Base(private val secure: Boolean = true) : ComponentActivity() {
    lateinit var body: LinearLayout
    lateinit var bar: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.statusBarColor = NAVY
        window.navigationBarColor = NAVY
    }

    fun page(title: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(NAVY)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(10))
        }
        bar.addView(tv(title, 21f, WHITE, true), LinearLayout.LayoutParams(0, W, 1f))
        root.addView(bar)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(4), dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(M, 0, 1f))
        setContentView(root)
    }

    fun barAction(label: String, onClick: () -> Unit) {
        bar.addView(tv(label, 14f, GOLD, true).apply {
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { onClick() }
        })
    }

    fun tv(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    fun rounded(color: Int, r: Int = 14) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
    }

    fun button(label: String, primary: Boolean = true, onClick: () -> Unit) = tv(label, 15f, if (primary) NAVY else GOLD, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = if (primary) rounded(GOLD) else rounded(CARD)
        setOnClickListener { onClick() }
    }

    fun input(hint: String, type: Int = InputType.TYPE_CLASS_TEXT) = EditText(this).apply {
        this.hint = hint
        inputType = type
        setTextColor(WHITE)
        setHintTextColor(MUTED)
        textSize = 16f
        background = rounded(CARD, 10)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        textDirection = View.TEXT_DIRECTION_LOCALE
    }

    fun add(v: View, top: Int = 10) {
        body.addView(v, LinearLayout.LayoutParams(M, W).apply { topMargin = dp(top) })
    }

    fun note(s: String, color: Int = MUTED) = add(tv(s, 14f, color).apply { setLineSpacing(0f, 1.2f) })

    fun card(title: String, sub: String, badge: String = "", badgeColor: Int = GOLD, onLong: (() -> Unit)? = null, onClick: (() -> Unit)?) {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(CARD)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            if (onClick != null) setOnClickListener { onClick() }
            if (onLong != null) setOnLongClickListener { onLong(); true }
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(title, 16f, WHITE, true))
        if (sub.isNotEmpty()) col.addView(tv(sub, 13f, MUTED))
        row.addView(col, LinearLayout.LayoutParams(0, W, 1f))
        if (badge.isNotEmpty()) row.addView(tv(badge, 13f, badgeColor, true).apply { setPadding(dp(8), 0, 0, 0) })
        add(row, 8)
    }

    fun clear() = body.removeAllViews()

    fun dialog(): AlertDialog.Builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)

    fun confirm(msg: String, yes: String = "أيوه", onYes: () -> Unit) {
        dialog().setMessage(msg).setPositiveButton(yes) { _, _ -> onYes() }.setNegativeButton("لا", null).show()
    }

    fun askText(title: String, hints: List<String>, values: List<String> = emptyList(), type: Int = InputType.TYPE_CLASS_TEXT, onOk: (List<String>) -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val fields = hints.mapIndexed { i, h ->
            input(h, type).also {
                it.setText(values.getOrNull(i) ?: "")
                box.addView(it, LinearLayout.LayoutParams(M, W).apply { topMargin = dp(8) })
            }
        }
        dialog().setTitle(title).setView(box)
            .setPositiveButton("تمام") { _, _ -> onOk(fields.map { it.text.toString().trim() }) }
            .setNegativeButton("إلغاء", null).show()
    }

    fun choose(title: String, items: List<String>, onPick: (Int) -> Unit) {
        dialog().setTitle(title).setItems(items.toTypedArray()) { _, i -> onPick(i) }.show()
    }

    /** A non-cancelable progress box. Returns (dialog, setText). */
    fun progress(msg: String, onCancel: (() -> Unit)? = null): Pair<AlertDialog, (String) -> Unit> {
        val t = tv(msg, 16f, WHITE).apply { setPadding(dp(24), dp(20), dp(24), dp(8)) }
        val b = dialog().setView(t).setCancelable(false)
        if (onCancel != null) b.setNegativeButton("إلغاء") { _, _ -> onCancel() }
        val d = b.show()
        return d to { s: String -> t.text = s }
    }

    /** Runs a suspending job and shows a friendly message if it fails. */
    fun job(block: suspend () -> Unit) {
        lifecycleScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(friendly(e))
            }
        }
    }
}
