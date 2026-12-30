package app.kliq.lite.android.fast

import android.app.Application
import app.kliq.lite.android.fast.IrohConstants.PREF_CONTACT_PREFIX
import app.kliq.lite.android.fast.IrohConstants.PREF_SECRET_KEY
import app.kliq.lite.android.fast.IrohConstants.PROP_NODE_ID
import computer.iroh.Connection
import computer.iroh.Endpoint
import computer.iroh.EndpointAddr
import computer.iroh.EndpointId
import computer.iroh.EndpointOptions
import computer.iroh.IrohAndroid
import computer.iroh.SecretKey
import computer.iroh.presetN0
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.briarproject.bramble.api.Pair
import org.briarproject.bramble.api.contact.event.ContactRemovedEvent
import org.briarproject.bramble.api.event.Event
import org.briarproject.bramble.api.event.EventListener
import org.briarproject.bramble.api.plugin.ConnectionHandler
import org.briarproject.bramble.api.plugin.Plugin
import org.briarproject.bramble.api.plugin.Plugin.State
import org.briarproject.bramble.api.plugin.PluginCallback
import org.briarproject.bramble.api.plugin.TransportId
import org.briarproject.bramble.api.plugin.duplex.AbstractDuplexTransportConnection
import org.briarproject.bramble.api.plugin.duplex.DuplexPlugin
import org.briarproject.bramble.api.plugin.duplex.DuplexTransportConnection
import org.briarproject.bramble.api.properties.TransportProperties
import org.briarproject.bramble.api.rendezvous.KeyMaterialSource
import org.briarproject.bramble.api.rendezvous.RendezvousEndpoint
import org.briarproject.bramble.api.settings.Settings
import org.briarproject.bramble.api.settings.event.SettingsUpdatedEvent
import org.briarproject.bramble.api.data.BdfList
import org.briarproject.bramble.api.keyagreement.KeyAgreementListener
import org.briarproject.bramble.util.StringUtils
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.logging.Level.WARNING
import java.util.logging.Logger

/**
 * Direct connections over iroh, for contacts where the user turned on fast
 * mode. The endpoint only runs while at least one contact has it on, and
 * connections from any other node are refused.
 */
internal class IrohPlugin(
    private val app: Application,
    private val ioExecutor: Executor,
    private val callback: PluginCallback,
) : DuplexPlugin, EventListener, VideoShare.Channel {

    companion object {
        const val MAX_LATENCY = 30_000L
        private const val MAX_IDLE_TIME = 30_000
        private const val POLLING_INTERVAL = 60_000
        private const val CONNECT_TIMEOUT = 30_000L
        private val ALPN = "kliq/sync/1".toByteArray()
        // First bytes of a video request. A sync stream starts with a
        // pseudorandom tag of the same length
        private val VIDEO = "KLIQ-VIDEO-GET-1".toByteArray()
        private val LOG = Logger.getLogger(IrohPlugin::class.java.name)
    }

    private val lock = Any()
    private val connections =
        ConcurrentHashMap<String, CopyOnWriteArrayList<Connection>>()

    @Volatile
    private var endpoint: Endpoint? = null

    @Volatile
    private var allowed: Set<String> = emptySet()

    @Volatile
    private var state = State.STARTING_STOPPING

    private var secretKey: ByteArray? = null
    private var stopped = false

    override fun getId(): TransportId = IrohConstants.ID

    override fun getMaxLatency(): Long = MAX_LATENCY

    override fun getMaxIdleTime(): Int = MAX_IDLE_TIME

    override fun getState(): State = state

    override fun getReasonsDisabled(): Int =
        if (state == State.DISABLED) Plugin.REASON_USER else 0

    override fun shouldPoll() = true

    override fun getPollingInterval() = POLLING_INTERVAL

    override fun start() {
        VideoShare.channel = this
        val settings = callback.settings
        try {
            var key = settings[PREF_SECRET_KEY]
            if (key == null) {
                key = StringUtils.toHexString(SecretKey.generate().toBytes())
                val s = Settings()
                s[PREF_SECRET_KEY] = key
                callback.mergeSettings(s)
            }
            val bytes = StringUtils.fromHexString(key)
            secretKey = bytes
            // Only the public key is shared, it reveals no address
            val p = TransportProperties()
            p[PROP_NODE_ID] = StringUtils.toHexString(
                SecretKey.fromBytes(bytes).`public`().toBytes())
            callback.mergeLocalProperties(p)
            synchronized(lock) {
                allowed = allowedNodes(settings)
                update()
            }
        } catch (e: Throwable) {
            // Includes a missing native library on unusual devices
            LOG.log(WARNING, "Could not start iroh", e)
            setState(State.DISABLED)
        }
    }

    override fun stop() {
        VideoShare.channel = null
        synchronized(lock) {
            stopped = true
            close()
        }
    }

    private fun allowedNodes(s: Settings): Set<String> =
        s.entries.filter {
            it.key.startsWith(PREF_CONTACT_PREFIX) && it.value.isNotEmpty()
        }.map { it.value }.toSet()

    // Starts or stops the endpoint to match the settings. Holds the lock.
    private fun update() {
        val key = secretKey ?: return
        if (stopped) return
        if (allowed.isEmpty()) {
            close()
            setState(State.DISABLED)
            return
        }
        for ((node, list) in connections) {
            if (node !in allowed) list.forEach { closeQuietly(it) }
        }
        if (endpoint != null) return
        try {
            IrohAndroid.installAndroidContext(app)
            val e = runBlocking {
                Endpoint.bind(EndpointOptions(preset = presetN0(),
                    secretKey = key, alpns = listOf(ALPN)))
            }
            endpoint = e
            Thread({ accept(e) }, "iroh-accept").start()
            setState(State.ACTIVE)
        } catch (e: Throwable) {
            LOG.log(WARNING, "Could not bind iroh", e)
            setState(State.INACTIVE)
        }
    }

    private fun close() {
        val e = endpoint ?: return
        endpoint = null
        connections.values.forEach { list -> list.forEach { closeQuietly(it) } }
        connections.clear()
        try {
            runBlocking { e.shutdown() }
        } catch (ex: Exception) {
            LOG.log(WARNING, "Error closing endpoint", ex)
        }
    }

    private fun setState(s: State) {
        state = s
        callback.pluginStateChanged(s)
    }

    private fun closeQuietly(c: Connection) {
        try {
            c.close(0L, ByteArray(0))
        } catch (e: Exception) {
            LOG.log(WARNING, "Error closing connection", e)
        }
    }

    private fun accept(e: Endpoint) {
        while (endpoint === e) {
            try {
                val incoming = runBlocking { e.acceptNext() } ?: return
                ioExecutor.execute { handleIncoming(incoming) }
            } catch (ex: Exception) {
                if (endpoint === e) LOG.log(WARNING, "Accept failed", ex)
            }
        }
    }

    private fun handleIncoming(incoming: computer.iroh.Incoming) {
        try {
            val sync = runBlocking {
                var result: Transport? = null
                val opened = withTimeoutOrNull(CONNECT_TIMEOUT) {
                    val c = incoming.accept().connect()
                    val node = StringUtils.toHexString(c.remoteId().toBytes())
                    if (node !in allowed) {
                        closeQuietly(c)
                        null
                    } else {
                        val stream = c.acceptBi()
                        val head = readExactly(stream.recv(), VIDEO.size)
                        Triple(c, stream, node) to head
                    }
                }
                if (opened != null) {
                    val (c, stream, node) = opened.first
                    if (opened.second.contentEquals(VIDEO)) {
                        serveVideo(c, stream, node)
                    } else {
                        result = Transport(c, stream, node, opened.second)
                    }
                }
                result
            }
            sync?.let { callback.handleConnection(it) }
        } catch (e: Exception) {
            LOG.log(WARNING, "Incoming connection failed", e)
        }
    }

    private suspend fun readExactly(
        recv: computer.iroh.RecvStream,
        length: Int,
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        while (out.size() < length) {
            val data = recv.read((length - out.size()).toUInt())
            if (data.isEmpty()) throw java.io.EOFException()
            out.write(data)
        }
        return out.toByteArray()
    }

    // Request: magic, 32 byte hash, 8 byte offset. Response: the bytes
    private suspend fun serveVideo(
        c: Connection,
        stream: computer.iroh.BiStream,
        node: String,
    ) {
        val list = connections.getOrPut(node) { CopyOnWriteArrayList() }
        list.add(c)
        try {
            val request = readExactly(stream.recv(), 40)
            val hash = StringUtils.toHexString(request.copyOfRange(0, 32))
                .lowercase()
            val offset = java.nio.ByteBuffer.wrap(request, 32, 8).long
            val file = VideoShare.file(app, hash)
            val send = stream.send()
            // Never serve a stale or corrupted cache entry. The hash is the
            // content address advertised in the video reference.
            if (offset >= 0 && file.isFile && offset <= file.length() &&
                VideoShare.isValidBlob(file, hash)) {
                file.inputStream().use { input ->
                    input.channel.position(offset)
                    val buf = ByteArray(65536)
                    while (node in allowed) {
                        val n = input.read(buf)
                        if (n == -1) break
                        send.writeAll(buf.copyOfRange(0, n))
                    }
                }
            }
            send.finish()
            withTimeoutOrNull(CONNECT_TIMEOUT) { send.stopped() }
        } finally {
            list.remove(c)
            closeQuietly(c)
        }
    }

    override fun fetch(
        node: String,
        hash: String,
        size: Long,
        part: java.io.File,
    ): Boolean {
        val e = endpoint ?: return false
        // Only connect to people the user turned fast mode on for
        val peer = allowed.firstOrNull { it.equals(node, true) } ?: return false
        return try {
            runBlocking {
                val c = withTimeoutOrNull(CONNECT_TIMEOUT) {
                    val id = EndpointId.fromBytes(StringUtils.fromHexString(peer))
                    e.connect(EndpointAddr(id, null, emptyList()), ALPN)
                } ?: return@runBlocking false
                val list = connections.getOrPut(peer) { CopyOnWriteArrayList() }
                list.add(c)
                try {
                    val stream = c.openBi()
                    var got = part.length()
                    val request = java.nio.ByteBuffer.allocate(40)
                        .put(StringUtils.fromHexString(hash)).putLong(got).array()
                    stream.send().writeAll(VIDEO + request)
                    java.io.FileOutputStream(part, true).use { out ->
                        while (got < size) {
                            val data = withTimeoutOrNull(CONNECT_TIMEOUT) {
                                stream.recv().read(65536u)
                            } ?: break
                            if (data.isEmpty() || got + data.size > size) break
                            out.write(data)
                            got += data.size
                        }
                    }
                    got == size
                } finally {
                    list.remove(c)
                    closeQuietly(c)
                }
            }
        } catch (ex: Exception) {
            LOG.info("Video transfer failed: " + ex.javaClass.simpleName)
            false
        }
    }

    override fun poll(
        properties: Collection<Pair<TransportProperties, ConnectionHandler>>,
    ) {
        for (pair in properties) {
            val p = pair.first
            val handler = pair.second
            ioExecutor.execute {
                createConnection(p)?.let { handler.handleConnection(it) }
            }
        }
    }

    override fun createConnection(
        p: TransportProperties,
    ): DuplexTransportConnection? {
        val e = endpoint ?: return null
        val node = p[PROP_NODE_ID] ?: return null
        if (node !in allowed) return null
        return try {
            runBlocking {
                withTimeoutOrNull(CONNECT_TIMEOUT) {
                    val id = EndpointId.fromBytes(StringUtils.fromHexString(node))
                    // iroh looks up the current address for this node ID
                    val c = e.connect(EndpointAddr(id, null, emptyList()), ALPN)
                    Transport(c, c.openBi(), node)
                }
            }
        } catch (ex: Exception) {
            LOG.info("Could not connect: " + ex.javaClass.simpleName)
            null
        }
    }

    override fun eventOccurred(e: Event) {
        if (e is SettingsUpdatedEvent && e.namespace == id.string) {
            val s = e.settings
            // Set here so quick toggles are applied in event order
            allowed = allowedNodes(s)
            ioExecutor.execute { synchronized(lock) { update() } }
        } else if (e is ContactRemovedEvent) {
            // Removing or blocking a contact also ends fast mode for them
            val s = Settings()
            s[PREF_CONTACT_PREFIX + e.contactId.int] = ""
            ioExecutor.execute { callback.mergeSettings(s) }
        }
    }

    override fun supportsKeyAgreement() = false

    override fun createKeyAgreementListener(
        localCommitment: ByteArray,
    ): KeyAgreementListener? = null

    override fun createKeyAgreementConnection(
        remoteCommitment: ByteArray,
        descriptor: BdfList,
    ): DuplexTransportConnection? = null

    override fun supportsRendezvous() = false

    override fun createRendezvousEndpoint(
        k: KeyMaterialSource,
        alice: Boolean,
        incoming: ConnectionHandler,
    ): RendezvousEndpoint? = null

    private inner class Transport(
        private val connection: Connection,
        stream: computer.iroh.BiStream,
        private val node: String,
        head: ByteArray? = null,
    ) : AbstractDuplexTransportConnection(this@IrohPlugin) {

        private val send = stream.send()
        private val recv = stream.recv()

        init {
            connections.getOrPut(node) { CopyOnWriteArrayList() }
                .add(connection)
            remote.put(PROP_NODE_ID, node)
        }

        private val wire = object : InputStream() {
            override fun read(): Int {
                val b = ByteArray(1)
                return if (read(b, 0, 1) == -1) -1 else b[0].toInt() and 0xff
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                val data = io { recv.read(minOf(len, 65536).toUInt()) }
                if (data.isEmpty()) return -1
                data.copyInto(b, off)
                return data.size
            }
        }

        // Puts back the bytes read to tell sync and video streams apart
        private val input: InputStream = if (head == null) wire else
            java.io.SequenceInputStream(java.io.ByteArrayInputStream(head), wire)

        private val output = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

            override fun write(b: ByteArray, off: Int, len: Int) {
                if (len == 0) return
                io { send.writeAll(b.copyOfRange(off, off + len)) }
            }
        }

        override fun getInputStream(): InputStream = input

        override fun getOutputStream(): OutputStream = output

        override fun closeConnection(exception: Boolean) {
            connections[node]?.remove(connection)
            try {
                if (!exception) {
                    // Wait for the data to arrive before closing
                    runBlocking {
                        withTimeoutOrNull(5_000) {
                            send.finish()
                            send.stopped()
                        }
                    }
                }
            } catch (e: Exception) {
                LOG.info("Stream already closed")
            }
            closeQuietly(connection)
        }

        private fun <T> io(block: suspend () -> T): T = try {
            runBlocking { block() }
        } catch (e: Exception) {
            throw java.io.IOException(e)
        }
    }
}
