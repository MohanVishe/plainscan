package io.github.mohanvishe.plainscan

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.Result
import com.google.zxing.common.BitMatrix
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Codes are drawn by ZXing's own writers inside the tests: no image files.
class DecoderTest {

    /** A drawn code as grey bytes, on a white border so it looks like a photo of paper. */
    private class Grey(val data: ByteArray, val width: Int, val height: Int)

    private fun draw(text: String, format: BarcodeFormat, width: Int, height: Int, inverted: Boolean = false): Grey {
        val hints = mapOf(EncodeHintType.MARGIN to 4)
        val matrix: BitMatrix = MultiFormatWriter().encode(text, format, width, height, hints)
        val border = 40
        val w = matrix.width + 2 * border
        val h = matrix.height + 2 * border
        val dark: Byte = if (inverted) 0xf0.toByte() else 0x10
        val light: Byte = if (inverted) 0x10 else 0xf0.toByte()
        val data = ByteArray(w * h) { light }
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x, y]) data[(y + border) * w + x + border] = dark
        }
        return Grey(data, w, h)
    }

    private fun assertReads(text: String, format: BarcodeFormat, width: Int, height: Int, expected: String = text) {
        val code = draw(text, format, width, height)
        val result = decodeImage(code.data, code.width, code.height)
        assertNotNull("$format not read", result)
        assertEquals(format, result!!.barcodeFormat)
        assertEquals(expected, result.text)
    }

    @Test
    fun readsEverySupportedFormatFromAnImage() {
        assertReads("https://example.com/menu?table=4", BarcodeFormat.QR_CODE, 300, 300)
        assertReads("Data Matrix 123", BarcodeFormat.DATA_MATRIX, 200, 200)
        assertReads("Aztec 123", BarcodeFormat.AZTEC, 200, 200)
        assertReads("PDF417 boarding pass", BarcodeFormat.PDF_417, 600, 200)
        assertReads("5901234123457", BarcodeFormat.EAN_13, 400, 120)
        assertReads("96385074", BarcodeFormat.EAN_8, 300, 120)
        assertReads("036000291452", BarcodeFormat.UPC_A, 400, 120)
        assertReads("01234565", BarcodeFormat.UPC_E, 300, 120)
        assertReads("PlainScan-128", BarcodeFormat.CODE_128, 500, 120)
        assertReads("PLAINSCAN39", BarcodeFormat.CODE_39, 600, 120)
        assertReads("CODE93", BarcodeFormat.CODE_93, 400, 120)
        // ZXing drops Codabar's start and stop letters.
        assertReads("A40156B", BarcodeFormat.CODABAR, 400, 120, expected = "40156")
        assertReads("00012345678905", BarcodeFormat.ITF, 500, 120)
    }

    @Test
    fun readsABarcodeTurnedSideways() {
        val code = draw("5901234123457", BarcodeFormat.EAN_13, 400, 120)
        val turned = rotate(code.data, code.width, code.height)
        val result = decodeImage(turned, code.height, code.width)
        assertEquals("5901234123457", result?.text)
    }

    @Test
    fun readsALightOnDarkQrCode() {
        val code = draw("inverted", BarcodeFormat.QR_CODE, 300, 300, inverted = true)
        assertEquals("inverted", decodeImage(code.data, code.width, code.height)?.text)
    }

    @Test
    fun liveFramesReadEitherWayRound() {
        val decoder = FrameDecoder()
        val qr = draw("live", BarcodeFormat.QR_CODE, 300, 300)
        assertEquals("live", decoder.decode(qr.data, qr.width, qr.height)?.text)

        // A camera frame is NV21: the grey plane, then half as many colour bytes after it.
        val bar = draw("PlainScan-128", BarcodeFormat.CODE_128, 500, 120)
        val upright = rotate(bar.data, bar.width, bar.height)
        val frame = upright + ByteArray(upright.size / 2)
        val turnedBack = rotate(frame, bar.height, bar.width)
        assertEquals("PlainScan-128", decoder.decode(turnedBack, bar.width, bar.height)?.text)
    }

    @Test
    fun returnsNothingForABlankImage() {
        assertNull(decodeImage(ByteArray(200 * 200) { 0x7f }, 200, 200))
    }

    @Test
    fun rotatesClockwise() {
        // 1 2 3        4 1
        // 4 5 6   ->   5 2
        //              6 3
        val turned = rotate(byteArrayOf(1, 2, 3, 4, 5, 6), 3, 2)
        assertArrayEquals(byteArrayOf(4, 1, 5, 2, 6, 3), turned)
    }

    @Test
    fun luminanceWeighsGreenDouble() {
        val grey = luminance(intArrayOf(0xffffffff.toInt(), 0xff000000.toInt(), 0xff00ff00.toInt()))
        assertArrayEquals(byteArrayOf(0xff.toByte(), 0, 0x7f), grey)
    }

    // ---- What the result screen shows ----

    private fun scan(text: String, format: BarcodeFormat = BarcodeFormat.QR_CODE) =
        describe(Result(text, null, null, format))

    @Test
    fun webAddressesCanBeOpened() {
        val s = scan("https://example.com/a?b=c")
        assertEquals("Link", s.kind)
        assertEquals("https://example.com/a?b=c", s.link)
        assertEquals("example.com", s.host)
        assertEquals("QR code", s.format)
    }

    @Test
    fun otherSchemesAreOnlyShownAsText() {
        for (text in listOf(
            "javascript:alert(1)",
            "intent://scan/#Intent;scheme=zxing;package=com.example;end",
            "file:///sdcard/secret.txt",
            "content://com.example.provider/1",
            "market://details?id=com.example",
        )) {
            val s = scan(text)
            assertNull(text, s.link)
            assertEquals(text, s.raw)
        }
    }

    @Test
    fun addressesWithAUserPartAreNotOffered() {
        assertNull(webHost("https://bank.example@evil.example/login"))
        assertNull(scan("https://bank.example@evil.example/login").link)
    }

    @Test
    fun lookAlikeHostsShowAsPunycode() {
        assertEquals("xn--bcher-kva.example", webHost("https://bücher.example/"))
        assertEquals("example.com", webHost("HTTP://EXAMPLE.COM/"))
    }

    @Test
    fun wifiIsTextAndMarkedSensitive() {
        val s = scan("WIFI:S:Home;T:WPA;P:secret123;;")
        assertEquals("Wi-Fi", s.kind)
        assertNull(s.link)
        assertTrue(s.sensitive)
        assertEquals("Network: Home\nPassword: secret123\nSecurity: WPA", s.text)
        assertEquals("Network: Cafe", scan("WIFI:S:Cafe;T:nopass;;").text)
    }

    @Test
    fun contactsAndPlainTextAreText() {
        val contact = scan("BEGIN:VCARD\nVERSION:3.0\nN:Doe;Jane\nTEL:+15551234567\nEND:VCARD")
        assertEquals("Contact", contact.kind)
        assertNull(contact.link)
        assertFalse(contact.sensitive)
        assertTrue(contact.text.contains("Jane"))

        val text = scan("just some words")
        assertEquals("Text", text.kind)
        assertEquals("just some words", text.text)
    }

    @Test
    fun productNumbersAreNamed() {
        val s = scan("5901234123457", BarcodeFormat.EAN_13)
        assertEquals("EAN-13", s.format)
        assertEquals("Product number", s.kind)
    }
}
