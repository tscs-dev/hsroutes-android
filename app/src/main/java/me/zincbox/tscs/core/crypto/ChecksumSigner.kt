package me.zincbox.tscs.core.crypto

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Generates `X-BCS-CHECKSUM` header values for the two BCS request scenarios.
 *
 * Both use MD5 → Base64(NO_WRAP). The date component is a UTC hour-bucket
 * formatted as `yyyyMMddHH`.
 */
object ChecksumSigner {

    private fun utcHourBucket(date: Date): String {
        val fmt = SimpleDateFormat("yyyyMMddHH", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(date)
    }

    /**
     * **Scene A** — general API / image / WebView requests.
     *
     * Input: `"{uuid}114514{yyyyMMddHH}1919.810"`
     */
    fun signApi(uuid: String, date: Date = Date()): String {
        val input = "${uuid}114514${utcHourBucket(date)}1919.810"
        return base64Md5(input)
    }

    /**
     * **Scene B** — package file download requests.
     *
     * Input: `"{packId}B{authorEmail}C{uuid}S{yyyyMMddHH}114514-1919.810"`
     *
     * Note the hyphen (`-`) between `114514` and `1919.810`, which differs from Scene A.
     */
    fun signDownload(
        packId: String,
        authorEmail: String,
        uuid: String,
        date: Date = Date(),
    ): String {
        val input = "${packId}B${authorEmail}C${uuid}S${utcHourBucket(date)}114514-1919.810"
        return base64Md5(input)
    }

    private fun base64Md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest)
    }
}
