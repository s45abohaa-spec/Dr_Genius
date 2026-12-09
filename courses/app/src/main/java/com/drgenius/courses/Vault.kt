package com.drgenius.courses

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Downloaded lessons are stored encrypted (AES-CTR) inside the app's private folder.
 * The file key is itself locked by a key in the Android Keystore, which never leaves the phone,
 * so a copied file is useless on any other device and can't be opened by a normal video player.
 */
object Vault {
    private const val MASTER = "drcourse_master"
    private const val PREFS = "vault"
    @Volatile private var cached: SecretKey? = null

    fun dir(c: Context) = File(c.filesDir, "vault").apply { mkdirs() }
    fun file(c: Context, l: Lesson) = File(File(dir(c), l.courseId).apply { mkdirs() }, "${l.id}.enc")
    fun has(c: Context, l: Lesson) = file(c, l).exists()

    fun wipe(c: Context) {
        dir(c).deleteRecursively()
    }

    /** Removes downloads of courses the student no longer has. */
    fun prune(c: Context, keep: Set<String>) {
        dir(c).listFiles()?.forEach { if (it.isDirectory && it.name !in keep) it.deleteRecursively() }
    }

    private fun master(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(MASTER, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(MASTER, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return g.generateKey()
    }

    @Synchronized
    fun key(c: Context): SecretKey {
        cached?.let { return it }
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val wrapped = prefs.getString("k", null)
        val iv = prefs.getString("iv", null)
        val raw: ByteArray
        if (wrapped != null && iv != null) {
            val ci = Cipher.getInstance("AES/GCM/NoPadding")
            ci.init(Cipher.DECRYPT_MODE, master(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            raw = ci.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
        } else {
            raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val ci = Cipher.getInstance("AES/GCM/NoPadding")
            ci.init(Cipher.ENCRYPT_MODE, master())
            prefs.edit()
                .putString("k", Base64.encodeToString(ci.doFinal(raw), Base64.NO_WRAP))
                .putString("iv", Base64.encodeToString(ci.iv, Base64.NO_WRAP))
                .apply()
            wipe(c) // a new key can't read old files
        }
        return SecretKeySpec(raw, "AES").also { cached = it }
    }

    /** File layout: 16-byte IV, then AES-CTR encrypted video. */
    fun encrypt(c: Context, input: InputStream, out: File) {
        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val ci = Cipher.getInstance("AES/CTR/NoPadding")
        ci.init(Cipher.ENCRYPT_MODE, key(c), IvParameterSpec(iv))
        FileOutputStream(out).use { o ->
            o.write(iv)
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) o.write(ci.update(buf, 0, n))
            }
            ci.doFinal()?.let { o.write(it) }
        }
    }

    /** A decrypting cipher positioned at [pos] bytes into the video. */
    fun cipherAt(key: SecretKey, iv: ByteArray, pos: Long): Cipher {
        val ctr = iv.copyOf()
        var carry = pos / 16
        var i = 15
        while (i >= 0 && carry != 0L) {
            val sum = (ctr[i].toInt() and 0xFF) + (carry and 0xFF).toInt()
            ctr[i] = sum.toByte()
            carry = (carry ushr 8) + (sum ushr 8)
            i--
        }
        val ci = Cipher.getInstance("AES/CTR/NoPadding")
        ci.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(ctr))
        val skip = (pos % 16).toInt()
        if (skip > 0) ci.update(ByteArray(skip))
        return ci
    }
}

/** Lets the video player read an encrypted file, decrypting in memory as it plays. */
@UnstableApi
class VaultDataSource(private val key: SecretKey) : BaseDataSource(false) {
    private var raf: RandomAccessFile? = null
    private var cipher: Cipher? = null
    private var remaining = 0L
    private var uri: Uri? = null
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val f = RandomAccessFile(File(dataSpec.uri.path ?: ""), "r")
        raf = f
        val iv = ByteArray(16)
        f.seek(0)
        f.readFully(iv)
        val plain = f.length() - 16
        if (dataSpec.position > plain) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        f.seek(16 + dataSpec.position)
        cipher = Vault.cipherAt(key, iv, dataSpec.position)
        remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else plain - dataSpec.position
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val want = minOf(length.toLong(), remaining).toInt()
        val n = raf!!.read(buffer, offset, want)
        if (n < 0) return C.RESULT_END_OF_INPUT
        val dec = cipher!!.update(buffer, offset, n) ?: ByteArray(0)
        System.arraycopy(dec, 0, buffer, offset, dec.size)
        remaining -= dec.size
        bytesTransferred(dec.size)
        return dec.size
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try {
            raf?.close()
        } finally {
            raf = null
            cipher = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }
}
