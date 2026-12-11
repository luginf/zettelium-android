package com.zettelium.app.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Décodage/rechiffrement des notes chiffrées à la QOwnNotes (`qon-crypto: 2`), pour
 * compatibilité avec des dépôts partagés/synchronisés avec cet outil — voir CLAUDE.md.
 * Format et primitives reconstitués depuis le code source de QOwnNotes
 * (`src/entities/note.cpp` + `src/libraries/botan/botanwrapper.cpp`, `EncryptV2`/`DecryptV2`) :
 * PBKDF2-HMAC-SHA1 sur 64 octets (32 = clé AES, 32 = clé MAC), AES-256-CBC-PKCS7,
 * HMAC-SHA1(macKey, nonce || texte chiffré). PBKDF2 est réimplémenté ici à la main
 * (RFC 8018) plutôt que via `SecretKeyFactory` : ce dernier n'a pas de garantie
 * documentée sur l'encodage des octets d'un mot de passe non-ASCII (accents), alors que
 * Qt/Botan encodent le mot de passe en UTF-8 (`QString::toStdString()`) — l'implémentation
 * manuelle ci-dessous contrôle cet encodage explicitement pour rester compatible.
 */
object NoteCrypto {
    const val ENCRYPTION_PRE = "<!-- BEGIN ENCRYPTED TEXT --"
    const val ENCRYPTION_POST = "-- END ENCRYPTED TEXT -->"
    const val WARNING_COMMENT = "<!-- This note is encrypted. Do not edit the text between the " +
        "BEGIN ENCRYPTED TEXT and END ENCRYPTED TEXT markers manually, or the note will not be " +
        "decryptable anymore. -->"

    const val DEFAULT_ITERATIONS = 300_000
    private const val VERSION = 2
    private const val SALT_BYTES = 32
    private const val NONCE_BYTES = 16
    private const val KDF_NAME = "PBKDF2-HMAC-SHA1"
    private const val CIPHER_NAME = "AES-256-CBC-PKCS7-HMAC-SHA1"

    data class Envelope(
        val cipherTextBase64: String,
        val saltBase64: String,
        val nonceBase64: String,
        val macBase64: String,
        val iterations: Int,
    )

    /** [range] couvre le bloc ENTIER (marqueurs BEGIN/END inclus) — voir [buildDecryptedText]. */
    data class EncryptedBlockMatch(val range: IntRange, val envelope: Envelope?)

    private val blockRegex = Regex(
        Regex.escape(ENCRYPTION_PRE) + "\\s+(.+)\\s+" + Regex.escape(ENCRYPTION_POST),
        RegexOption.DOT_MATCHES_ALL,
    )

    /** Détecte un bloc chiffré dans [content] — `envelope` nul si les marqueurs sont présents
     *  mais l'en-tête ne correspond pas au format `qon-crypto: 2` attendu (corrompu/version
     *  future/manuel). */
    fun findEncryptedBlock(content: String): EncryptedBlockMatch? {
        val match = blockRegex.find(content) ?: return null
        return EncryptedBlockMatch(match.range, parseEnvelope(match.groupValues[1]))
    }

    /** Parsing de l'en-tête `qon-crypto: 2\n...\n\n<base64>` — traduction directe de
     *  `parseNoteEncryptionEnvelope` (note.cpp), même conditions de rejet. */
    private fun parseEnvelope(rawPayload: String): Envelope? {
        val payload = rawPayload.trim()
        val lines = payload.split("\n")
        if (lines.isEmpty() || lines.first().trim() != "qon-crypto: $VERSION") return null

        val metadata = mutableMapOf<String, String>()
        var cipherTextLine = -1
        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line.isEmpty()) {
                cipherTextLine = i + 1
                break
            }
            val separatorIndex = line.indexOf(':')
            if (separatorIndex <= 0) return null
            metadata[line.substring(0, separatorIndex).trim()] = line.substring(separatorIndex + 1).trim()
        }
        if (cipherTextLine < 0 || cipherTextLine >= lines.size) return null

        val iterations = metadata["kdf-iterations"]?.toIntOrNull() ?: return null
        val cipherText = lines.subList(cipherTextLine, lines.size).joinToString("\n").trim()

        if (metadata["qon-crypto"] != VERSION.toString() ||
            metadata["kdf"] != KDF_NAME ||
            metadata["cipher"] != CIPHER_NAME ||
            metadata["salt"].isNullOrEmpty() ||
            metadata["nonce"].isNullOrEmpty() ||
            metadata["mac"].isNullOrEmpty() ||
            cipherText.isEmpty()
        ) {
            return null
        }
        return Envelope(cipherText, metadata["salt"]!!, metadata["nonce"]!!, metadata["mac"]!!, iterations)
    }

    private fun buildEnvelopeText(envelope: Envelope): String = buildString {
        append("qon-crypto: $VERSION\n")
        append("kdf: $KDF_NAME\n")
        append("kdf-iterations: ${envelope.iterations}\n")
        append("salt: ${envelope.saltBase64}\n")
        append("cipher: $CIPHER_NAME\n")
        append("nonce: ${envelope.nonceBase64}\n")
        append("mac: ${envelope.macBase64}\n\n")
        append(envelope.cipherTextBase64)
    }

    /**
     * Reconstruit le texte "logique" (déchiffré) de la note à partir du contenu brut du
     * disque : remplace le bloc chiffré entier (marqueurs inclus) par [plaintext], puis
     * retire le commentaire d'avertissement injecté à l'encryption — traduction de
     * `Note::getDecryptedNoteText` (note.cpp).
     */
    fun buildDecryptedText(rawContent: String, match: EncryptedBlockMatch, plaintext: String): String {
        val replaced = rawContent.substring(0, match.range.first) + plaintext +
            rawContent.substring(match.range.last + 1)
        return replaced.replace("\n$WARNING_COMMENT\n\n", "\n")
    }

    /**
     * Rechiffre le texte complet (titre + corps) de la note — traduction de
     * `Note::encryptNoteText` (note.cpp) : les 1-2 premières lignes restent en clair,
     * le reste (moins une éventuelle 3e ligne vide) devient le corps chiffré. Un salt/
     * nonce neufs sont générés à chaque appel (comme QOwnNotes), jamais réutilisés.
     */
    fun encryptNoteText(fullText: String, password: String, iterations: Int = DEFAULT_ITERATIONS): String {
        val lines = fullText.split(Regex("\r\n|\n\r|\r|\n"))
        val lineCount = lines.size
        val header = buildString {
            append(lines[0]).append('\n')
            if (lineCount > 1) append(lines[1]).append('\n')
        }
        val remaining = lines.toMutableList()
        remaining.removeAt(0)
        if (lineCount > 1 && remaining.isNotEmpty()) remaining.removeAt(0)
        if (lineCount > 2 && remaining.isNotEmpty() && remaining[0].isEmpty()) remaining.removeAt(0)
        val body = remaining.joinToString("\n").ifEmpty { " " }

        val envelope = encrypt(body, password, iterations)
        return buildString {
            append(header)
            append('\n')
            append(WARNING_COMMENT)
            append("\n\n")
            append(ENCRYPTION_PRE)
            append('\n')
            append(buildEnvelopeText(envelope))
            append('\n')
            append(ENCRYPTION_POST)
        }
    }

    /** `null` si le mot de passe est incorrect (échec de vérification du MAC) ou si
     *  l'envelope est illisible — jamais d'exception. */
    fun decrypt(envelope: Envelope, password: String): String? {
        return try {
            val salt = decodeBase64(envelope.saltBase64)
            val nonce = decodeBase64(envelope.nonceBase64)
            val cipherBytes = decodeBase64(envelope.cipherTextBase64)
            val expectedMac = decodeBase64(envelope.macBase64)

            val keyMaterial = pbkdf2HmacSha1(password.toByteArray(Charsets.UTF_8), salt, envelope.iterations, 64)
            val encryptionKey = keyMaterial.copyOfRange(0, 32)
            val macKey = keyMaterial.copyOfRange(32, 64)

            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(macKey, "HmacSHA1"))
            mac.update(nonce)
            val actualMac = mac.doFinal(cipherBytes)
            if (!java.security.MessageDigest.isEqual(actualMac, expectedMac)) {
                null
            } else {
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(encryptionKey, "AES"), IvParameterSpec(nonce))
                String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun encrypt(text: String, password: String, iterations: Int): Envelope {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }

        val keyMaterial = pbkdf2HmacSha1(password.toByteArray(Charsets.UTF_8), salt, iterations, 64)
        val encryptionKey = keyMaterial.copyOfRange(0, 32)
        val macKey = keyMaterial.copyOfRange(32, 64)

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(encryptionKey, "AES"), IvParameterSpec(nonce))
        val cipherBytes = cipher.doFinal(text.toByteArray(Charsets.UTF_8))

        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(macKey, "HmacSHA1"))
        mac.update(nonce)
        val macBytes = mac.doFinal(cipherBytes)

        return Envelope(
            cipherTextBase64 = encodeBase64(cipherBytes),
            saltBase64 = encodeBase64(salt),
            nonceBase64 = encodeBase64(nonce),
            macBase64 = encodeBase64(macBytes),
            iterations = iterations,
        )
    }

    // Base64 écrit à la main : java.util.Base64 exige l'API 26, android.util.Base64 n'existe pas en test JVM.
    private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private fun encodeBase64(data: ByteArray): String {
        val sb = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
            sb.append(B64[b0 shr 2]).append(B64[(b0 and 3) shl 4 or (b1 shr 4)])
            sb.append(if (i + 1 < data.size) B64[(b1 and 15) shl 2 or (b2 shr 6)] else '=')
            sb.append(if (i + 2 < data.size) B64[b2 and 63] else '=')
            i += 3
        }
        return sb.toString()
    }

    private fun decodeBase64Bytes(value: String): ByteArray {
        val clean = value.trimEnd('=')
        val out = java.io.ByteArrayOutputStream(clean.length * 3 / 4)
        var acc = 0
        var bits = 0
        for (ch in clean) {
            val v = B64.indexOf(ch)
            require(v >= 0) { "Illegal base64 character" }
            acc = acc shl 6 or v
            bits += 6
            if (bits >= 8) { bits -= 8; out.write((acc shr bits) and 0xFF) }
        }
        return out.toByteArray()
    }

    private fun decodeBase64(value: String): ByteArray =
        decodeBase64Bytes(value.filterNot { it.isWhitespace() })

    /** PBKDF2-HMAC-SHA1 (RFC 8018) implémenté à la main — voir la note de tête du fichier. */
    private fun pbkdf2HmacSha1(password: ByteArray, salt: ByteArray, iterations: Int, lengthBytes: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(password, "HmacSHA1"))
        val hLen = mac.macLength
        val blockCount = (lengthBytes + hLen - 1) / hLen
        val output = ByteArray(blockCount * hLen)
        val blockIndexBytes = ByteArray(4)

        for (blockIndex in 1..blockCount) {
            blockIndexBytes[0] = (blockIndex ushr 24).toByte()
            blockIndexBytes[1] = (blockIndex ushr 16).toByte()
            blockIndexBytes[2] = (blockIndex ushr 8).toByte()
            blockIndexBytes[3] = blockIndex.toByte()

            mac.reset()
            mac.update(salt)
            var u = mac.doFinal(blockIndexBytes)
            val t = u.copyOf()
            for (iteration in 2..iterations) {
                mac.reset()
                u = mac.doFinal(u)
                for (k in t.indices) t[k] = (t[k].toInt() xor u[k].toInt()).toByte()
            }
            System.arraycopy(t, 0, output, (blockIndex - 1) * hLen, hLen)
        }
        return output.copyOf(lengthBytes)
    }
}
