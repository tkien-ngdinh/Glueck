package com.glueck.app.features.g4_care_coordination.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.security.SecureRandom

/**
 * Result of classifying a scanned or manually entered QR code on S22 (C22).
 */
sealed interface C22ScannedCode {
    /** Full QR payload encoding a single-use household device pairing token. */
    data class PairToken(
        val householdId: String,
        val tokenId: String,
        val pairCode: String,
    ) : C22ScannedCode

    /** Short manual pairing code entered without scanning (e.g. `GLK-PAIR-8492`). */
    data class ManualPairCode(val pairCode: String) : C22ScannedCode

    /** Shared care asset QR/code (e.g. `GLUECK-ASSET-BP01` or `TB-018`). */
    data class AssetCode(val qrCode: String) : C22ScannedCode

    /** Blank or malformed QR content. */
    data object Invalid : C22ScannedCode
}

/**
 * Pure-JVM square QR module matrix suitable for Compose Canvas rendering and JVM unit testing.
 *
 * @property size Number of modules per side (e.g. 25, 29, 33).
 * @property modules Row-major boolean grid where `true` indicates a dark module.
 */
data class C22QrMatrix(
    val size: Int,
    val modules: BooleanArray,
) {
    /** Returns true when module at `(x, y)` is dark. */
    fun isDark(x: Int, y: Int): Boolean =
        x in 0 until size && y in 0 until size && modules[y * size + x]

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is C22QrMatrix) return false
        return size == other.size && modules.contentEquals(other.modules)
    }

    override fun hashCode(): Int = 31 * size + modules.contentHashCode()
}

/**
 * Stateless codec for C22 QR device-pairing payloads, short manual codes, and real scannable
 * ZXing QR matrices using high error correction (`ErrorCorrectionLevel.H`, 30% tolerance)
 * so the centered Glueck brand badge never degrades scannability on real Android cameras.
 */
object C22QrCodec {

    private const val PAIR_PREFIX = "GLUECK-PAIR"
    private const val MANUAL_CODE_PREFIX = "GLK-PAIR-"
    private const val MAX_RAW_LENGTH = 256
    private val OPAQUE_ID_REGEX = Regex("^[A-Za-z0-9._:-]{1,128}$")
    private val MANUAL_PAIR_REGEX = Regex("^GLK-PAIR-[A-Z0-9]{4,16}$")
    private const val CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    private val secureRandom = SecureRandom()

    /**
     * Generates a human-readable single-use pairing code (e.g. `GLK-PAIR-7K4M`).
     *
     * @param nextIndex Optional deterministic index generator for unit tests.
     * @return Formatted pairing code string.
     */
    fun generatePairCode(
        nextIndex: (bound: Int) -> Int = { bound -> secureRandom.nextInt(bound) },
    ): String {
        val suffix = CharArray(4) { CODE_ALPHABET[nextIndex(CODE_ALPHABET.length)] }
        return MANUAL_CODE_PREFIX + String(suffix)
    }

    /**
     * Builds the canonical QR payload scanned by CameraX + ML Kit on the joining device.
     *
     * @param householdId Target household document ID.
     * @param tokenId Single-use Firestore token document ID.
     * @param pairCode Human-readable verification code stored on the token document.
     * @return Pipe-delimited QR payload string (`GLUECK-PAIR|<householdId>|<tokenId>|<pairCode>`).
     */
    fun encodePairPayload(householdId: String, tokenId: String, pairCode: String): String =
        "$PAIR_PREFIX|${householdId.trim()}|${tokenId.trim()}|${pairCode.trim().uppercase()}"

    /**
     * Classifies raw QR barcode text or manually typed input into a typed [C22ScannedCode].
     *
     * @param raw Scanned barcode raw string or manual input.
     * @return Parsed [C22ScannedCode] variant.
     */
    fun parseQrCode(raw: String): C22ScannedCode {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_RAW_LENGTH) {
            return C22ScannedCode.Invalid
        }

        if (trimmed.startsWith("$PAIR_PREFIX|", ignoreCase = true)) {
            val parts = trimmed.split('|')
            if (parts.size != 4) return C22ScannedCode.Invalid
            val householdId = parts[1].trim()
            val tokenId = parts[2].trim()
            val pairCode = parts[3].trim().uppercase()
            val validIds = OPAQUE_ID_REGEX.matches(householdId) &&
                !householdId.contains("..") &&
                OPAQUE_ID_REGEX.matches(tokenId) &&
                !tokenId.contains("..") &&
                pairCode.length in 6..64
            return if (validIds) {
                C22ScannedCode.PairToken(householdId, tokenId, pairCode)
            } else {
                C22ScannedCode.Invalid
            }
        }

        val upper = trimmed.uppercase()
        if (MANUAL_PAIR_REGEX.matches(upper)) {
            return C22ScannedCode.ManualPairCode(upper)
        }

        return C22ScannedCode.AssetCode(trimmed)
    }

    /**
     * Encodes [content] into a real, ISO/IEC 18004 scannable QR module matrix via ZXing Core.
     *
     * @param content Non-blank QR payload string.
     * @return [C22QrMatrix] on success, or null when [content] is blank or encoding fails.
     */
    fun encodeQrMatrix(content: String): C22QrMatrix? {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 0,
            )
            val bitMatrix = QRCodeWriter().encode(trimmed, BarcodeFormat.QR_CODE, 0, 0, hints)
            val size = bitMatrix.width
            val modules = BooleanArray(size * size)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    modules[y * size + x] = bitMatrix.get(x, y)
                }
            }
            C22QrMatrix(size = size, modules = modules)
        }.getOrNull()
    }
}
