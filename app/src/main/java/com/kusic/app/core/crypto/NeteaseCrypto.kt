package com.kusic.app.core.crypto

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object NeteaseCrypto {

    private const val IV = "0102030405060708"
    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val RSA_EXPONENT = "010001"
    private const val RSA_MODULUS =
        "e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"

    private val secureRandom = SecureRandom()

    fun encryptWeApi(jsonPayload: String): Map<String, String> {
        val secretKey = buildSecretKey()
        val firstPass = aesCbcEncryptBase64(
            jsonPayload.toByteArray(Charsets.UTF_8),
            PRESET_KEY.toByteArray(Charsets.UTF_8)
        )
        val params = aesCbcEncryptBase64(
            firstPass.toByteArray(Charsets.UTF_8),
            secretKey.toByteArray(Charsets.UTF_8)
        )
        val reversedBytes = secretKey.reversed().toByteArray(Charsets.UTF_8)
        val m = BigInteger(1, reversedBytes)
        val e = BigInteger(RSA_EXPONENT, 16)
        val n = BigInteger(RSA_MODULUS, 16)
        val encSecKey = m.modPow(e, n).toString(16).padStart(256, '0')
        return mapOf("params" to params, "encSecKey" to encSecKey)
    }

    fun encryptEApi(apiPath: String, jsonPayload: String): Map<String, String> {
        val message = "nobody${apiPath}use${jsonPayload}md5forencrypt"
        val digest = md5LowerHex(message)
        val plain = "${apiPath}-36cd479b6b5-${jsonPayload}-36cd479b6b5-${digest}"
        val params = aesEcbEncryptHexUpper(
            plain.toByteArray(Charsets.UTF_8),
            EAPI_KEY.toByteArray(Charsets.UTF_8)
        )
        return mapOf("params" to params)
    }

    private fun buildSecretKey(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        val sb = StringBuilder(16)
        for (b in bytes) {
            sb.append(BASE62[(b.toInt() and 0xFF) % 62])
        }
        return sb.toString()
    }

    internal fun aesCbcEncryptBase64(data: ByteArray, key: ByteArray): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            IvParameterSpec(IV.toByteArray(Charsets.UTF_8))
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(data))
    }

    internal fun aesEcbEncryptHexUpper(data: ByteArray, key: ByteArray): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data).joinToString("") { "%02X".format(it) }
    }

    private fun md5LowerHex(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
