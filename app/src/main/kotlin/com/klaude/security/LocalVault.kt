package com.klaude.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class LocalVault(context: Context, private val keyAlias: String = KEY_ALIAS) {
    private val directory = File(context.noBackupFilesDir, "vault")

    enum class Entry(val fileName: String) { CREDENTIAL("credential"), USAGE("usage"), CODEX("codex") }

    sealed interface Read {
        data class Found(val bytes: ByteArray) : Read
        data object Missing : Read
        data object ReconnectRequired : Read
    }

    fun write(entry: Entry, bytes: ByteArray) = synchronized(lock) {
        require(bytes.size <= MAX_PAYLOAD)
        val keyStore = keyStore()
        val key = keyStore.getKey(keyAlias, null) as? SecretKey ?: generateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == NONCE_BYTES)
        cipher.updateAAD(entry.fileName.toByteArray(Charsets.UTF_8))
        val ciphertext = cipher.doFinal(bytes)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Vault directory unavailable")
        val file = AtomicFile(File(directory, entry.fileName))
        val stream = file.startWrite()
        try {
            stream.write(FORMAT)
            stream.write(cipher.iv)
            stream.write(ciphertext)
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            throw e
        }
    }

    fun read(entry: Entry): Read = synchronized(lock) {
        val file = AtomicFile(File(directory, entry.fileName))
        val record = try {
            file.openRead().use { input -> input.readNBytesCompat(MAX_PAYLOAD + OVERHEAD + 1) }
        } catch (_: FileNotFoundException) {
            return@synchronized Read.Missing
        }
        if (record.size !in OVERHEAD..(MAX_PAYLOAD + OVERHEAD) || record[0].toInt() != FORMAT) {
            return@synchronized Read.ReconnectRequired
        }
        try {
            val key = keyStore().getKey(keyAlias, null) as? SecretKey
                ?: return@synchronized Read.ReconnectRequired
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, record, 1, NONCE_BYTES))
            cipher.updateAAD(entry.fileName.toByteArray(Charsets.UTF_8))
            Read.Found(cipher.doFinal(record, 1 + NONCE_BYTES, record.size - 1 - NONCE_BYTES))
        } catch (_: GeneralSecurityException) {
            Read.ReconnectRequired
        }
    }

    /** Removes one entry (sign out removes only the credential). */
    fun delete(entry: Entry) = synchronized(lock) {
        val file = File(directory, entry.fileName)
        AtomicFile(file).delete()
        if (file.exists()) throw IOException("Vault entry could not be removed")
    }

    // Attempt both removals so that an error in one does not leave the other untouched.
    fun wipe() = synchronized(lock) {
        val keyRemoval = runCatching { keyStore().deleteEntry(keyAlias) }
        val fileRemoval = !directory.exists() || directory.deleteRecursively()
        keyRemoval.getOrThrow()
        if (!fileRemoval) throw IOException("Vault files could not be removed")
    }

    private fun generateKey(): SecretKey = KeyGenerator
        .getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        .apply {
            init(
                KeyGenParameterSpec.Builder(
                    keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
        }.generateKey()

    private fun keyStore() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (output.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - output.size()))
            if (count == -1) break
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    companion object {
        internal const val KEY_ALIAS = "klaude.local-vault.v1"
        private const val PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT = 1
        private const val NONCE_BYTES = 12
        private const val OVERHEAD = 1 + NONCE_BYTES + 16
        private const val MAX_PAYLOAD = 256 * 1024
        private val lock = Any()
    }
}
