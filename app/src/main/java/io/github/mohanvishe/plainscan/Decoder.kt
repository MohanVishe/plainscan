package io.github.mohanvishe.plainscan

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.Result
import com.google.zxing.client.result.ParsedResultType
import com.google.zxing.client.result.ResultParser
import com.google.zxing.client.result.URIParsedResult
import com.google.zxing.client.result.WifiParsedResult
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.net.IDN
import java.net.URI

// Decoding and reading results. No Android classes here, so the JVM unit
// tests can run all of it.

/** Reads camera frames. One per camera thread: the reader keeps state. */
class FrameDecoder {
    private val reader = MultiFormatReader().apply { setHints(null) }

    /** [grey] holds at least [width] x [height] luminance bytes (an NV21 frame's Y plane does). */
    fun decode(grey: ByteArray, width: Int, height: Int): Result? =
        decodeWith(reader, grey, width, height, bothBinarizers = false)
}

private val imageHints = mapOf(
    DecodeHintType.TRY_HARDER to true,
    DecodeHintType.ALSO_INVERTED to true,
)

/**
 * Reads a still image, trying harder than the live camera does. QR, Data
 * Matrix, Aztec and PDF417 read at any angle; 1D barcodes only read across,
 * so the image is also tried turned 90 degrees.
 */
fun decodeImage(grey: ByteArray, width: Int, height: Int): Result? {
    val reader = MultiFormatReader().apply { setHints(imageHints) }
    return decodeWith(reader, grey, width, height, bothBinarizers = true)
        ?: decodeWith(reader, rotate(grey, width, height), height, width, bothBinarizers = true)
}

private fun decodeWith(reader: MultiFormatReader, grey: ByteArray, width: Int, height: Int, bothBinarizers: Boolean): Result? {
    val source = PlanarYUVLuminanceSource(grey, width, height, 0, 0, width, height, false)
    val bitmaps = if (bothBinarizers) {
        listOf(BinaryBitmap(HybridBinarizer(source)), BinaryBitmap(GlobalHistogramBinarizer(source)))
    } else {
        listOf(BinaryBitmap(HybridBinarizer(source)))
    }
    for (bitmap in bitmaps) {
        try {
            return reader.decodeWithState(bitmap)
        } catch (_: ReaderException) {
        } catch (_: RuntimeException) {
            // A ZXing bug on an odd frame must not crash the camera thread.
        } finally {
            reader.reset()
        }
    }
    return null
}

/** Luminance of ARGB pixels, with the weights ZXing's RGBLuminanceSource uses. */
fun luminance(pixels: IntArray): ByteArray = ByteArray(pixels.size) { i ->
    val p = pixels[i]
    val r = (p shr 16) and 0xff
    val g = (p shr 8) and 0xff
    val b = p and 0xff
    ((r + 2 * g + b) / 4).toByte()
}

/** The [width] x [height] grey image turned 90 degrees clockwise: [height] wide, [width] tall. */
fun rotate(grey: ByteArray, width: Int, height: Int, out: ByteArray = ByteArray(width * height)): ByteArray {
    for (y in 0 until height) {
        val row = y * width
        val column = height - 1 - y
        for (x in 0 until width) out[x * height + column] = grey[row + x]
    }
    return out
}

/** What a scan shows. [link] is set only for a web address the app may offer to open. */
class Scan(
    val format: String,
    val kind: String,
    val text: String,
    val raw: String,
    val link: String?,
    val host: String?,
    val sensitive: Boolean,
)

fun describe(result: Result): Scan {
    val parsed = ResultParser.parseResult(result)
    var link: String? = null
    var host: String? = null
    if (parsed is URIParsedResult) {
        webHost(parsed.uri)?.let { link = parsed.uri; host = it }
    }
    val kind = when (parsed.type) {
        ParsedResultType.URI -> if (link != null) "Link" else "Text"
        ParsedResultType.WIFI -> "Wi-Fi"
        ParsedResultType.ADDRESSBOOK -> "Contact"
        ParsedResultType.EMAIL_ADDRESS -> "Email"
        ParsedResultType.TEL -> "Phone number"
        ParsedResultType.SMS -> "SMS"
        ParsedResultType.GEO -> "Location"
        ParsedResultType.CALENDAR -> "Event"
        ParsedResultType.PRODUCT, ParsedResultType.ISBN -> "Product number"
        else -> "Text"
    }
    // A link is shown exactly as it would be opened; Wi-Fi with labels, since
    // ZXing's own layout ends in a bare "false"; everything else as ZXing lays it out.
    val text = link
        ?: (parsed as? WifiParsedResult)?.let { wifi ->
            listOfNotNull(
                "Network: ${wifi.ssid}",
                wifi.password?.takeIf { it.isNotEmpty() }?.let { "Password: $it" },
                wifi.networkEncryption?.takeIf { it.isNotEmpty() && it != "nopass" }?.let { "Security: $it" },
            ).joinToString("\n")
        }
        ?: parsed.displayResult.ifBlank { result.text }
    return Scan(
        format = formatName(result.barcodeFormat),
        kind = kind,
        text = text,
        raw = result.text,
        link = link,
        host = host,
        sensitive = parsed.type == ParsedResultType.WIFI,
    )
}

/**
 * The host of an http(s) address, in ASCII (punycode) so look-alike letters
 * show up, or null when the address must not be offered as a link: another
 * scheme (intent:, javascript:, file:, ...), no host, or a user part
 * ("https://bank.com@evil.example" goes to evil.example).
 */
fun webHost(address: String): String? {
    val uri = try {
        URI(address)
    } catch (_: Exception) {
        return null
    }
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (uri.rawUserInfo != null) return null
    // java.net.URI leaves host empty for non-ASCII names; the authority still has it.
    val host = uri.host ?: uri.authority?.substringBefore(':')?.takeIf { it.isNotEmpty() } ?: return null
    return try {
        IDN.toASCII(host).lowercase()
    } catch (_: IllegalArgumentException) {
        null
    }
}

fun formatName(format: BarcodeFormat): String = when (format) {
    BarcodeFormat.QR_CODE -> "QR code"
    BarcodeFormat.DATA_MATRIX -> "Data Matrix"
    BarcodeFormat.PDF_417 -> "PDF417"
    BarcodeFormat.AZTEC -> "Aztec"
    BarcodeFormat.MAXICODE -> "MaxiCode"
    BarcodeFormat.EAN_13 -> "EAN-13"
    BarcodeFormat.EAN_8 -> "EAN-8"
    BarcodeFormat.UPC_A -> "UPC-A"
    BarcodeFormat.UPC_E -> "UPC-E"
    BarcodeFormat.CODE_128 -> "Code 128"
    BarcodeFormat.CODE_39 -> "Code 39"
    BarcodeFormat.CODE_93 -> "Code 93"
    BarcodeFormat.CODABAR -> "Codabar"
    BarcodeFormat.ITF -> "ITF"
    BarcodeFormat.RSS_14 -> "GS1 DataBar"
    BarcodeFormat.RSS_EXPANDED -> "GS1 DataBar Expanded"
    else -> format.name
}
