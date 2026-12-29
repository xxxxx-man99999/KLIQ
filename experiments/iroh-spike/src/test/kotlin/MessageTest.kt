import computer.iroh.Endpoint
import computer.iroh.EndpointOptions
import computer.iroh.RelayMode
import computer.iroh.presetN0
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals

private val ALPN = "kliq/spike/0".toByteArray()

class MessageTest {
    @Test
    fun sendsMessageDirectly() = runBlocking {
        withTimeout(60_000) {
            val bob = Endpoint.bind(EndpointOptions(preset = presetN0(),
                alpns = listOf(ALPN), relayMode = RelayMode.disabled()))
            val alice = Endpoint.bind(EndpointOptions(preset = presetN0(),
                relayMode = RelayMode.disabled()))

            val received = async {
                val conn = bob.acceptNext()!!.accept().connect()
                val stream = conn.acceptBi()
                val message = String(stream.recv().readToEnd(1024u))
                stream.send().writeAll("ok".toByteArray())
                stream.send().finish()
                conn.closed()
                message
            }

            val conn = alice.connect(bob.addr(), ALPN)
            val stream = conn.openBi()
            stream.send().writeAll("hello from KLIQ".toByteArray())
            stream.send().finish()
            assertEquals("ok", String(stream.recv().readToEnd(64u)))
            conn.close(0, "bye".toByteArray())
            assertEquals("hello from KLIQ", received.await())

            alice.shutdown()
            bob.shutdown()
        }
    }
}
