package app.kliq.lite.android.fast

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Videos too big for a blog post. The post only names the video, and fast mode
 * contacts fetch it from the author over iroh into app-private storage.
 */
object VideoShare {

    class Ref(
        @JvmField val node: String,
        @JvmField val hash: String,
        @JvmField val size: Long,
        @JvmField val caption: String,
    )

    interface Channel {
        /** Appends the missing bytes to part. Blocks until done or failed. */
        fun fetch(node: String, hash: String, size: Long, part: File): Boolean
    }

    @Volatile
    @JvmStatic
    var channel: Channel? = null

    private val TOKEN =
        Regex("\\[kliq-video:([0-9a-f]{64}):([0-9a-f]{64}):([0-9]{1,12})]")

    private val busy = HashSet<String>()

    @JvmStatic
    fun token(node: String, hash: String, size: Long): String {
        require(node.matches(Regex("[0-9a-f]{64}")))
        require(hash.matches(Regex("[0-9a-f]{64}")))
        require(size > 0)
        return "[kliq-video:$node:$hash:$size]"
    }

    @JvmStatic
    fun parse(text: String): Ref? {
        val m = TOKEN.find(text) ?: return null
        val (node, hash, encodedSize) = m.destructured
        val size = encodedSize.toLongOrNull() ?: return null
        if (size <= 0) return null
        return Ref(node, hash, size, text.removeRange(m.range))
    }

    @JvmStatic
    fun file(ctx: Context, hash: String) =
        File(File(ctx.filesDir, "kliq_videos"), "$hash.mp4")

    /** Copies a picked video into the app and returns its hash and size. */
    @JvmStatic
    @Throws(IOException::class)
    fun add(ctx: Context, uri: Uri): android.util.Pair<String, Long> {
        val dir = File(ctx.filesDir, "kliq_videos")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create video directory")
        val tmp = File.createTempFile("import", ".tmp", dir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = ctx.contentResolver.openInputStream(uri)
                ?: throw IOException("Cannot open selected video")
            input.use { i ->
                tmp.outputStream().use { o ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val n = i.read(buf)
                        if (n == -1) break
                        digest.update(buf, 0, n)
                        o.write(buf, 0, n)
                    }
                }
            }
            val hash = hex(digest.digest())
            val size = tmp.length()
            if (size <= 0) throw IOException("Selected video is empty")
            val target = file(ctx, hash)
            if (target.exists() && !target.delete()) {
                throw IOException("Cannot replace an invalid cached video")
            }
            if (!tmp.renameTo(target)) throw IOException("Cannot store selected video")
            return android.util.Pair(hash, size)
        } finally {
            tmp.delete()
        }
    }

    /** Returns the local copy, fetching it first if needed. Blocking. */
    @JvmStatic
    fun get(ctx: Context, ref: Ref): File? {
        if (ref.size <= 0 || !ref.node.matches(Regex("[0-9a-f]{64}")) ||
            !ref.hash.matches(Regex("[0-9a-f]{64}"))) return null

        val done = file(ctx, ref.hash)
        if (done.isFile && done.length() == ref.size && matchesHash(done, ref.hash)) {
            return done
        }
        if (done.exists() && !done.delete()) return null

        val c = channel ?: return null
        synchronized(busy) { if (!busy.add(ref.hash)) return null }
        try {
            done.parentFile?.let {
                if (!it.isDirectory && !it.mkdirs()) return null
            }
            // Keep a partial file so the next attempt can resume from its length.
            val part = File(done.path + ".part")
            if (part.length() > ref.size) part.delete()
            if (ref.size - part.length() > done.parentFile!!.usableSpace) return null
            if (!c.fetch(ref.node, ref.hash, ref.size, part)) return null
            if (part.length() != ref.size || !matchesHash(part, ref.hash)) {
                part.delete()
                return null
            }
            if (!part.renameTo(done)) return null
            return done
        } catch (e: IOException) {
            return null
        } finally {
            synchronized(busy) { busy.remove(ref.hash) }
        }
    }

    /** Verifies a stored blob before it is served to another contact. */
    @JvmStatic
    fun isValidBlob(file: File, expected: String): Boolean {
        if (!expected.matches(Regex("[0-9a-f]{64}"))) return false
        return matchesHash(file, expected)
    }

    private fun matchesHash(file: File, expected: String): Boolean {
        if (!file.isFile) return false
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    digest.update(buf, 0, n)
                }
            }
            hex(digest.digest()) == expected
        } catch (e: IOException) {
            false
        }
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}
