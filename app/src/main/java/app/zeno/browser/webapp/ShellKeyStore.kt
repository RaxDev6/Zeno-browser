/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.Date
import javax.security.auth.x500.X500Principal

/**
 * Manages the persistent RSA signing keypair stored in Android Keystore
 * for signing generated shell APKs with apksig (v1 + v2).
 */
object ShellKeyStore {
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "zeno_shell_apk_signer_v2"

    data class SigningMaterial(
        val privateKey: PrivateKey,
        val certificate: X509Certificate,
        val certSha256Hex: String,
    )

    @Synchronized
    fun getOrCreateSigningMaterial(): SigningMaterial {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            generateKey(keyStore)
        }
        val entry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
            ?: error("Keystore entry $KEY_ALIAS is missing or not a PrivateKeyEntry")
        val cert = entry.certificate as? X509Certificate
            ?: error("Certificate for $KEY_ALIAS is not an X509Certificate")
        val sha256 = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return SigningMaterial(
            privateKey = entry.privateKey,
            certificate = cert,
            certSha256Hex = WebAppRegistry.bytesToHex(sha256),
        )
    }

    private fun generateKey(keyStore: KeyStore) {
        val now = Date()
        val end = Calendar.getInstance().apply {
            time = now
            add(Calendar.YEAR, 25)
        }.time

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
        )
            .setKeySize(2048)
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            .setCertificateSubject(X500Principal("CN=Zeno Web Apps"))
            .setCertificateSerialNumber(BigInteger.ONE)
            .setCertificateNotBefore(now)
            .setCertificateNotAfter(end)
            .build()

        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEY_STORE)
        kpg.initialize(spec)
        kpg.generateKeyPair()
        // Reload to ensure entry is visible immediately on Android 11 Keystore implementations.
        keyStore.load(null)
    }
}
