package com.zettelium.app.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Faible nombre d'itérations dans ces tests (pas [NoteCrypto.DEFAULT_ITERATIONS]) — la
 *  correction de l'algorithme ne dépend pas du nombre d'itérations, seule la résistance
 *  aux attaques en dépend, non pertinent pour un test unitaire rapide. */
private const val TEST_ITERATIONS = 50

class NoteCryptoTest {
    private val sampleEnvelopeHeader = """
        qon-crypto: 2
        kdf: PBKDF2-HMAC-SHA1
        kdf-iterations: 300000
        salt: mSJNSY56VjGKMTiqjkcSi+eS0MVJu+mEdctwuL20iWE=
        cipher: AES-256-CBC-PKCS7-HMAC-SHA1
        nonce: D14ZbyZ5rh0yAosmWYMc/g==
        mac: O3Y2+3SyVvJuv29pjpaxPlGf/4c=

        dcRuSO13bcDTvtxaAsp6VcR3Ym4YvGAmu9i/EBufWO4=
    """.trimIndent()

    private fun sampleNote() = "= titre =\n\n" +
        "${NoteCrypto.WARNING_COMMENT}\n\n" +
        "${NoteCrypto.ENCRYPTION_PRE}\n" +
        "$sampleEnvelopeHeader\n" +
        NoteCrypto.ENCRYPTION_POST

    @Test
    fun `findEncryptedBlock detects the QOwnNotes marker pair and parses the header`() {
        val content = sampleNote()
        val block = NoteCrypto.findEncryptedBlock(content)
        assertNotNull(block)
        val envelope = block!!.envelope
        assertNotNull(envelope)
        assertEquals(300000, envelope!!.iterations)
        assertEquals("mSJNSY56VjGKMTiqjkcSi+eS0MVJu+mEdctwuL20iWE=", envelope.saltBase64)
        assertEquals("D14ZbyZ5rh0yAosmWYMc/g==", envelope.nonceBase64)
        assertEquals("O3Y2+3SyVvJuv29pjpaxPlGf/4c=", envelope.macBase64)
        assertEquals("dcRuSO13bcDTvtxaAsp6VcR3Ym4YvGAmu9i/EBufWO4=", envelope.cipherTextBase64)
    }

    @Test
    fun `findEncryptedBlock returns a null envelope for markers without a recognizable header`() {
        val content = "= titre =\n\n${NoteCrypto.ENCRYPTION_PRE}\nplain garbage\n${NoteCrypto.ENCRYPTION_POST}"
        val block = NoteCrypto.findEncryptedBlock(content)
        assertNotNull(block)
        assertNull(block!!.envelope)
    }

    @Test
    fun `findEncryptedBlock returns null when there are no markers at all`() {
        assertNull(NoteCrypto.findEncryptedBlock("= titre =\n\nUn paragraphe normal."))
    }

    @Test
    fun `encrypt then decrypt round-trips the body text exactly with the right password`() {
        val body = "Ceci est un secret avec des accents : café, éàïôû.\nDeuxième ligne."
        val fullText = "= titre =\n\n$body"
        val encrypted = NoteCrypto.encryptNoteText(fullText, "correct horse battery staple", TEST_ITERATIONS)

        val block = NoteCrypto.findEncryptedBlock(encrypted)
        assertNotNull(block)
        val envelope = block!!.envelope
        assertNotNull(envelope)

        // Le CORPS chiffré/déchiffré est restitué octet pour octet.
        val plaintext = NoteCrypto.decrypt(envelope!!, "correct horse battery staple")
        assertNotNull(plaintext)
        assertEquals(body, plaintext!!)

        // La reconstruction du texte COMPLET (voir `buildDecryptedText`) n'est en revanche pas
        // un aller-retour parfait sur les espacements : QOwnNotes insère toujours une ligne
        // vide séparatrice avant le commentaire d'avertissement à l'encryption (voir
        // `encryptNoteText`), et son retrait au déchiffrement (`buildDecryptedText`) n'en
        // efface qu'une seule — une ligne vide supplémentaire par rapport à l'original
        // subsiste après un aller-retour, comportement fidèle à `Note::getDecryptedNoteText`
        // (note.cpp) telle qu'elle existe réellement dans QOwnNotes, pas une régression de
        // cette traduction.
        val decryptedFull = NoteCrypto.buildDecryptedText(encrypted, block, plaintext)
        assertEquals("= titre =\n\n\n$body", decryptedFull)
    }

    @Test
    fun `decrypt fails with the wrong password`() {
        val encrypted = NoteCrypto.encryptNoteText("= titre =\n\ncorps", "bonpassword", TEST_ITERATIONS)
        val envelope = NoteCrypto.findEncryptedBlock(encrypted)!!.envelope!!
        assertNull(NoteCrypto.decrypt(envelope, "mauvaispassword"))
    }

    @Test
    fun `decrypt fails when the ciphertext has been tampered with`() {
        val encrypted = NoteCrypto.encryptNoteText("= titre =\n\ncorps", "bonpassword", TEST_ITERATIONS)
        val envelope = NoteCrypto.findEncryptedBlock(encrypted)!!.envelope!!
        val tampered = envelope.copy(cipherTextBase64 = envelope.cipherTextBase64.dropLast(4) + "AAAA")
        assertNull(NoteCrypto.decrypt(tampered, "bonpassword"))
    }

    @Test
    fun `encryptNoteText keeps only the first two lines unencrypted`() {
        val fullText = "titre\nsous-titre\ncorps ligne 1\ncorps ligne 2"
        val encrypted = NoteCrypto.encryptNoteText(fullText, "pw", TEST_ITERATIONS)
        assertTrue(encrypted.startsWith("titre\nsous-titre\n"))
        assertTrue(encrypted.contains(NoteCrypto.WARNING_COMMENT))
        assertTrue(encrypted.contains(NoteCrypto.ENCRYPTION_PRE))
        assertTrue(encrypted.contains(NoteCrypto.ENCRYPTION_POST))
    }

    @Test
    fun `an empty body is encrypted as a single space rather than rejected`() {
        val encrypted = NoteCrypto.encryptNoteText("titre seul", "pw", TEST_ITERATIONS)
        val block = NoteCrypto.findEncryptedBlock(encrypted)!!
        val plaintext = NoteCrypto.decrypt(block.envelope!!, "pw")
        assertEquals(" ", plaintext)
    }
}
