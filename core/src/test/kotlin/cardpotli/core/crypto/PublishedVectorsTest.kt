package cardpotli.core.crypto

import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalStdlibApi::class)
class PublishedVectorsTest {
    private fun bytes(value: Int, count: Int) = ByteArray(count) { value.toByte() }
    private fun range(from: Int, to: Int) = ByteArray(to - from + 1) { (from + it).toByte() }

    @Test
    fun `Argon2id matches RFC 9106 section 5_3`() {
        val key = Argon2id.derive(
            secret = bytes(1, 32),
            salt = bytes(2, 16),
            settings = Argon2Settings(memoryKib = 32, passes = 3, lanes = 4),
            pepper = bytes(3, 8),
            associatedData = bytes(4, 12),
        )
        assertEquals("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659", key.toHexString())
    }

    @Test
    fun `HKDF matches RFC 5869 test case 1`() = checkHkdf(
        inputKey = bytes(0x0b, 22),
        salt = range(0x00, 0x0c),
        info = range(0xf0, 0xf9),
        pseudoRandomKey = "077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5",
        output = "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
    )

    @Test
    fun `HKDF matches RFC 5869 test case 2`() = checkHkdf(
        inputKey = range(0x00, 0x4f),
        salt = range(0x60, 0xaf),
        info = range(0xb0, 0xff),
        pseudoRandomKey = "06a6b88c5853361a06104c9ceb35b45cef760014904671014a193f40c15fc244",
        output = "b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c" +
            "59045a99cac7827271cb41c65e590e09da3275600c2f09b8367793a9aca3db71" +
            "cc30c58179ec3e87c14c01d5c1f3434f1d87",
    )

    @Test
    fun `HKDF matches RFC 5869 test case 3`() = checkHkdf(
        inputKey = bytes(0x0b, 22),
        salt = ByteArray(0),
        info = ByteArray(0),
        pseudoRandomKey = "19ef24a32c717b167f33a91d6f648bdf96596776afdb6377ac434c1c293ccb04",
        output = "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
    )

    private fun checkHkdf(inputKey: ByteArray, salt: ByteArray, info: ByteArray, pseudoRandomKey: String, output: String) {
        val key = Hkdf.extract(salt, inputKey)
        assertEquals(pseudoRandomKey, key.toHexString())
        assertEquals(output, Hkdf.expand(key, info, output.length / 2).toHexString())
    }
}
