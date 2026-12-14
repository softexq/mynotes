package com.mynotes.app

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/*
 * The encryption of backup files. A file is a short header followed by the data in 64 KB pieces, each
 * sealed with AES-256-GCM. A piece's nonce holds its position and whether it is the last one, and the
 * header is authenticated with every piece, so changing, reordering or cutting off any part is noticed.
 */

private val Magic = "MNBK".toByteArray(Charsets.US_ASCII)
private const val VERSION = 1
private const val PIECE = 64 * 1024
private const val TAG = 16

/** Deliberately slow, so that guessing passwords is slow too. */
private const val ROUNDS = 600_000

/** How a backup is locked. */
enum class Lock { Password, RecoveryKey }

class BackupHeader(val lock: Lock, val rounds: Int, val salt: ByteArray, val nonce: ByteArray) {
    val bytes: ByteArray
        get() = ByteBuffer.allocate(33).put(Magic).put(VERSION.toByte()).put(lock.ordinal.toByte())
            .putInt(rounds).put(salt).put(nonce).array()
}

/** Reads the start of a backup, or fails if the file is something else. */
fun readHeader(input: InputStream): BackupHeader {
    val data = DataInputStream(input)
    val magic = ByteArray(4).also(data::readFully)
    require(magic.contentEquals(Magic)) { "This is not a My Notes backup" }
    require(data.readByte().toInt() == VERSION) { "This backup was made by a newer version of My Notes" }
    val lock = Lock.entries.getOrNull(data.readByte().toInt())
    val rounds = data.readInt()
    require(lock != null && rounds in 0..5_000_000) { "This backup is damaged" }
    val salt = ByteArray(16).also(data::readFully)
    val nonce = ByteArray(7).also(data::readFully)
    return BackupHeader(lock, rounds, salt, nonce)
}

private fun newHeader(lock: Lock): BackupHeader {
    val random = SecureRandom()
    return BackupHeader(
        lock, if (lock == Lock.Password) ROUNDS else 0,
        ByteArray(16).also(random::nextBytes), ByteArray(7).also(random::nextBytes),
    )
}

/** The AES key for [secret], which is the password or the recovery key as typed. */
private fun key(header: BackupHeader, secret: String): SecretKeySpec {
    val bytes = if (header.lock == Lock.Password) {
        // The same letters can be typed as different characters; this makes them one.
        val password = Normalizer.normalize(secret, Normalizer.Form.NFC).toCharArray()
        val spec = PBEKeySpec(password, header.salt, header.rounds, 256)
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } else {
        // A recovery key is already random, so it needs no slow step.
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(header.salt, "HmacSHA256"))
        mac.doFinal(requireNotNull(decodeRecoveryKey(secret)) { "That is not a recovery key" })
    }
    return SecretKeySpec(bytes, "AES")
}

private fun seal(mode: Int, key: SecretKeySpec, header: BackupHeader, index: Int, last: Boolean, data: ByteArray, length: Int): ByteArray {
    val nonce = ByteBuffer.allocate(12).put(header.nonce).putInt(index).put((if (last) 1 else 0).toByte()).array()
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(mode, key, GCMParameterSpec(TAG * 8, nonce))
    cipher.updateAAD(header.bytes)
    return cipher.doFinal(data, 0, length)
}

/** Writes the header to [out] and returns the stream whose contents end up encrypted after it. Close it to finish. */
fun encrypting(out: OutputStream, lock: Lock, secret: String): OutputStream {
    val header = newHeader(lock)
    val key = key(header, secret)
    DataOutputStream(out).write(header.bytes)
    return object : OutputStream() {
        private val buffer = ByteArray(PIECE)
        private var filled = 0
        private var index = 0
        private var closed = false

        private fun flushPiece(last: Boolean) {
            out.write(seal(Cipher.ENCRYPT_MODE, key, header, index++, last, buffer, filled))
            filled = 0
        }

        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            var from = off
            var left = len
            while (left > 0) {
                // A full piece is only written once more follows, as the last one is marked.
                if (filled == PIECE) flushPiece(false)
                val n = minOf(left, PIECE - filled)
                System.arraycopy(b, from, buffer, filled, n)
                filled += n
                from += n
                left -= n
            }
        }

        override fun close() {
            if (closed) return
            closed = true
            flushPiece(true)
            out.close()
        }
    }
}

/**
 * The decrypted contents of [input], whose header has already been read. Reading fails with an
 * [javax.crypto.AEADBadTagException] if the secret is wrong or the file has been changed.
 */
fun decrypting(input: InputStream, header: BackupHeader, secret: String): InputStream {
    val key = key(header, secret)
    return object : InputStream() {
        private var next = readPiece()
        private var plain = ByteArray(0)
        private var at = 0
        private var index = 0
        private var done = false

        private fun readPiece(): ByteArray {
            val piece = ByteArray(PIECE + TAG)
            var n = 0
            while (n < piece.size) {
                val got = input.read(piece, n, piece.size - n)
                if (got < 0) break
                n += got
            }
            return if (n == piece.size) piece else piece.copyOf(n)
        }

        private fun fill(): Boolean {
            while (at == plain.size) {
                if (done) return false
                val piece = next
                next = readPiece()
                done = next.isEmpty()
                if (piece.size < TAG) throw IOException("This backup is cut short")
                plain = seal(Cipher.DECRYPT_MODE, key, header, index++, done, piece, piece.size)
                at = 0
            }
            return true
        }

        override fun read(): Int = if (fill()) plain[at++].toInt() and 0xFF else -1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!fill()) return -1
            val n = minOf(len, plain.size - at)
            System.arraycopy(plain, at, b, off, n)
            at += n
            return n
        }

        override fun close() = input.close()
    }
}

// Letters and digits without the ones that look alike (I, L, O, U).
private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
private const val KEY_BYTES = 20

/** 160 random bits as eight groups of four characters. */
fun newRecoveryKey(): String {
    val bytes = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
    val text = StringBuilder()
    var bits = 0
    var held = 0
    for (byte in bytes) {
        held = (held shl 8 or (byte.toInt() and 0xFF)) and 0xFFF
        bits += 8
        while (bits >= 5) {
            bits -= 5
            text.append(ALPHABET[held shr bits and 31])
        }
    }
    return text.chunked(4).joinToString("-")
}

/** The bytes of a typed recovery key, or null if it is not one. Spaces, dashes and case do not matter. */
fun decodeRecoveryKey(typed: String): ByteArray? {
    val text = typed.uppercase().filter { it.isLetterOrDigit() }.replace('O', '0').replace('I', '1').replace('L', '1')
    if (text.length != KEY_BYTES * 8 / 5 || text.any { it !in ALPHABET }) return null
    val bytes = ByteArray(KEY_BYTES)
    var bits = 0
    var held = 0
    var i = 0
    for (c in text) {
        held = (held shl 5 or ALPHABET.indexOf(c)) and 0xFFF
        bits += 5
        if (bits >= 8) {
            bits -= 8
            bytes[i++] = (held shr bits).toByte()
        }
    }
    return bytes
}
