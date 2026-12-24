package com.soundtrack.music

import com.soundtrack.music.data.source.KuwoSource
import com.soundtrack.music.data.source.crypto.EapiCrypto
import com.soundtrack.music.data.source.crypto.KuwoCrypto
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

class CryptoVectorsTest {

    @Test
    fun kuwoDesMatchesPythonReference() {
        // Vectors produced by musicdl.modules.utils.kuwoutils.KuwoMusicClientUtils (Python).
        val expected = mapOf(
            "12345678" to "Njw+DTAxpGxqY0iIU+Qd0Q==",
            "hello world 12345" to "xDYkFMt6l489Di5rk9CVWM070QBKSefP",
            "ylzsxkwm" to "4Yvbe7YNDx5qY0iIU+Qd0Q==",
        )
        for ((plain, b64) in expected) {
            val encrypted = KuwoCrypto.encrypt(plain.toByteArray(Charsets.UTF_8))
            assertEquals("encrypt $plain", b64, Base64.getEncoder().encodeToString(encrypted))
            val decrypted = KuwoCrypto.decrypt(Base64.getDecoder().decode(b64))
            assertEquals("decrypt $plain", plain, String(decrypted, 0, plain.toByteArray().size, Charsets.UTF_8))
        }
    }

    @Test
    fun kuwoQueryAndLyricParamsMatchPython() {
        val query = "user=0&corp=kuwo&source=kwplayer_ar_5.1.0.0_B_jiakong_vh.apk&p2p=1&type=convert_url2&sig=0&format=mp3&rid=MUSIC_228908"
        assertEquals(
            "3HxQnWXTNdQ6RbicYxLOyHAu64fVpKoBz43BshH4RFaGBPBi+8dZdGuvz4Hu9TAfA75CH9prKR/wLP/IiYIvJoWxgCvU/gETNIqiGvqcuuscRcbgESVmpm7oNjCqzuWEIZJuWAS1Zw43FNLCKKA7Ia0qll1uA5NY",
            KuwoCrypto.encryptQuery(query),
        )
        assertEquals(
            "DBYAHlReXEpRUEAeCgxVEgAORRgLG0MXCRgaCwoRAB5UAwEaBAkEBhwaXxcAHVReSAsMAVEkOj0wJjpeW1dXSV1DABsMFkRU",
            KuwoCrypto.lyricParams("228908"),
        )
    }

    @Test
    fun kuwoXorIsSymmetric() {
        val data = "abc123".toByteArray()
        val key = "yeelion".toByteArray()
        val enc = KuwoCrypto.xor(data, key)
        assertEquals("1807065d5b5c", enc.joinToString("") { "%02x".format(it) })
        assertEquals("abc123", String(KuwoCrypto.xor(enc, key)))
    }

    @Test
    fun eapiMatchesPythonReference() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", EapiCrypto.md5Hex("abc"))
        assertEquals(
            "fa90b329e9614f79e79598f37dc2edb487f00d1bc4c9b24cd57e6c318b9073569338432cd7d98d1a3626e997a2c5312198710b14da6f387c905e9dd9ea948060317f2b9e9ed1864f44d1d6a14668c07838ee098e8bb4f101108c01343010965ec2dec2a02b1a11c17d831729f0d7e9e13c350e268b2c9418b62a6aa03b6deca8",
            EapiCrypto.encryptParams(
                "https://interface3.music.163.com/eapi/song/enhance/player/url/v1",
                "{\"ids\":[123],\"level\":\"standard\"}",
            ),
        )
    }

    @Test
    fun kuwoRawLyricConversionMatchesPython() {
        val raw = "[00:01.000]<0,300>Hello <300,400>world\n" +
            "[00:02.000]<0,0>你好世界\n" +
            "[00:02.000]<0,0>Hello world\n" +
            "[00:03.500]<0,0>\n" +
            "[00:04.000]<0,0>Plain line\n"
        val expected = "[00:01.000]Hello world\n" +
            "[00:01.000]你好世界\n" +
            "[00:02.000]Hello world\n" +
            "[00:04.000]Plain line\n"
        assertEquals(expected, KuwoSource().convertRawLrc(raw))
    }
}
