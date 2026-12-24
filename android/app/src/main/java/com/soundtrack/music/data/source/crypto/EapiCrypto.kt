package com.soundtrack.music.data.source.crypto

import java.net.URI
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/** Netease eapi encryption ported from musicdl's neteaseutils.EapiCryptoUtils. */
object EapiCrypto {
    private val AES_KEY = "e82ckenh8dichen8".toByteArray(Charsets.UTF_8)

    private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    fun md5Hex(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return digest.toHex()
    }

    fun aesEcbPkcs5Hex(plain: ByteArray, key: ByteArray): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(plain).toHex()
    }

    /**
     * @param url endpoint, e.g. https://interface3.music.163.com/eapi/song/enhance/player/url/v1
     * @param payloadJson JSON text of the payload (must be the exact text that gets embedded)
     */
    fun encryptParams(url: String, payloadJson: String): String {
        val path = (runCatching { URI(url).path }.getOrNull() ?: url).replace("/eapi/", "/api/")
        val digest = md5Hex("nobody${path}use${payloadJson}md5forencrypt")
        val params = "$path-36cd479b6b5-$payloadJson-36cd479b6b5-$digest"
        return aesEcbPkcs5Hex(params.toByteArray(Charsets.UTF_8), AES_KEY)
    }
}
