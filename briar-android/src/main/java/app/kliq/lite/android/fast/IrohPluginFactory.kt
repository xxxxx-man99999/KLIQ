package app.kliq.lite.android.fast

import android.app.Application
import org.briarproject.bramble.api.event.EventBus
import org.briarproject.bramble.api.plugin.PluginCallback
import org.briarproject.bramble.api.plugin.TransportId
import org.briarproject.bramble.api.plugin.duplex.DuplexPlugin
import org.briarproject.bramble.api.plugin.duplex.DuplexPluginFactory
import java.util.concurrent.Executor

class IrohPluginFactory(
    private val app: Application,
    private val ioExecutor: Executor,
    private val eventBus: EventBus,
) : DuplexPluginFactory {

    override fun getId(): TransportId = IrohConstants.ID

    override fun getMaxLatency(): Long = IrohPlugin.MAX_LATENCY

    override fun createPlugin(callback: PluginCallback): DuplexPlugin {
        val plugin = IrohPlugin(app, ioExecutor, callback)
        eventBus.addListener(plugin)
        return plugin
    }
}
