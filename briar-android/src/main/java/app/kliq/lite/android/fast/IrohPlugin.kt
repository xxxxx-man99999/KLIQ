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
) : DuplexPlugin, EventListener {

    companion object {
        const val MAX_LATENCY = 30_000L
        private const val MAX_IDLE_TIME = 30_000
        private const val POLLING_INTERVAL = 60_000
        private const val CONNECT_TIMEOUT = 30_000L
        private val ALPN = "kliq/sync/1".toByteArray()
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
            runBlocking {
                withTimeoutOrNull(CONNECT_TIMEOUT) {
                    val c = incoming.accept().connect()
                    val node = StringUtils.toHexString(c.remoteId().toBytes())
                    if (node !in allowed) {
                        closeQuietly(c)
                        null
                    } else {
                        Transport(c, c.acceptBi(), node)
                    }
                }
            }?.let { callback.handleConnection(it) }
        } catch (e: Exception) {
            LOG.log(WARNING, "Incoming connection failed", e)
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
            ioExecutor.execute {
                synchronized(lock) {
                    allowed = allowedNodes(s)
                    update()
                }
            }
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
    ) : AbstractDuplexTransportConnection(this@IrohPlugin) {

        private val send = stream.send()
        private val recv = stream.recv()

        init {
            connections.getOrPut(node) { CopyOnWriteArrayList() }
                .add(connection)
            remote.put(PROP_NODE_ID, node)
        }

        private val input = object : InputStream() {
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
