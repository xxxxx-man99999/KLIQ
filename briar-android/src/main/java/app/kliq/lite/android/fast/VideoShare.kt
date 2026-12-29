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

    // A visible token, because post HTML is sanitised and comments are lost
    private val TOKEN =
        Regex("\\[kliq-video:([0-9a-f]{64}):([0-9a-f]{64}):([0-9]{1,12})]")
    private val busy = HashSet<String>()

    @JvmStatic
    fun token(node: String, hash: String, size: Long) =
        "[kliq-video:$node:$hash:$size]"

    @JvmStatic
    fun parse(text: String): Ref? {
        val m = TOKEN.find(text) ?: return null
        val (node, hash, size) = m.destructured
        return Ref(node, hash, size.toLong(), text.removeRange(m.range))
    }

    @JvmStatic
    fun file(ctx: Context, hash: String) =
        File(File(ctx.filesDir, "kliq_videos"), "$hash.mp4")

    /** Copies a picked video into the app and returns its hash and size. */
    @JvmStatic
    @Throws(IOException::class)
    fun add(ctx: Context, uri: Uri): android.util.Pair<String, Long> {
        val dir = File(ctx.filesDir, "kliq_videos")
        dir.mkdirs()
        val tmp = File.createTempFile("import", ".tmp", dir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = ctx.contentResolver.openInputStream(uri)
                ?: throw IOException()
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
            if (size == 0L || !tmp.renameTo(file(ctx, hash))) throw IOException()
            return android.util.Pair(hash, size)
        } finally {
            tmp.delete()
        }
    }

    /** Returns the local copy, fetching it first if needed. Blocking. */
    @JvmStatic
    fun get(ctx: Context, ref: Ref): File? {
        val done = file(ctx, ref.hash)
        if (done.length() == ref.size) return done
        val c = channel ?: return null
        synchronized(busy) { if (!busy.add(ref.hash)) return null }
        try {
            done.parentFile?.mkdirs()
            // A partial file is kept, so the next try resumes it
            val part = File(done.path + ".part")
            if (part.length() > ref.size) part.delete()
            if (ref.size - part.length() > done.parentFile!!.usableSpace) {
                return null
            }
            if (!c.fetch(ref.node, ref.hash, ref.size, part)) return null
            val digest = MessageDigest.getInstance("SHA-256")
            part.inputStream().use { i ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = i.read(buf)
                    if (n == -1) break
                    digest.update(buf, 0, n)
                }
            }
            if (hex(digest.digest()) != ref.hash || !part.renameTo(done)) {
                part.delete()
                return null
            }
            return done
        } catch (e: IOException) {
            return null
        } finally {
            synchronized(busy) { busy.remove(ref.hash) }
        }
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}
