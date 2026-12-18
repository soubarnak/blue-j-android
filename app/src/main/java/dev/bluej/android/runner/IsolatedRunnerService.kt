package dev.bluej.android.runner

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Isolated Android service running in the `:runner` process.
 * Loads compiled student DEX bytes via [InMemoryDexClassLoader] and delegates execution
 * to [RunnerEngine] so hung or crashing student code cannot destabilize the IDE UI process.
 */
class IsolatedRunnerService : Service() {

    private val benchStore = ObjectBenchStore()
    private val terminalEvents = ConcurrentLinkedQueue<TerminalEvent>()

    @Volatile
    private var runnerEngine: RunnerEngine? = null

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                RunnerProtocol.TX_HANDSHAKE -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    reply?.writeNoException()
                    reply?.writeInt(Process.myPid())
                    return true
                }

                RunnerProtocol.TX_LOAD_DEX -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    val dexBytes = data.createByteArray() ?: ByteArray(0)
                    loadDex(dexBytes)
                    reply?.writeNoException()
                    return true
                }

                RunnerProtocol.TX_INSTANTIATE -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    val className = data.readString() ?: ""
                    val instanceName = data.readString() ?: ""
                    val args = data.createStringArrayList() ?: emptyList()
                    val result = engineOrFailure()?.instantiate(className, instanceName, args)
                        ?: InvocationResult.failure("No DEX loaded; compile project first")
                    reply?.let {
                        it.writeNoException()
                        RunnerProtocol.writeInvocationResult(it, result)
                    }
                    return true
                }

                RunnerProtocol.TX_INVOKE_METHOD -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    val instanceName = data.readString() ?: ""
                    val methodName = data.readString() ?: ""
                    val args = data.createStringArrayList() ?: emptyList()
                    val result = engineOrFailure()?.invokeMethod(instanceName, methodName, args)
                        ?: InvocationResult.failure("No DEX loaded; compile project first")
                    reply?.let {
                        it.writeNoException()
                        RunnerProtocol.writeInvocationResult(it, result)
                    }
                    return true
                }

                RunnerProtocol.TX_REMOVE_INSTANCE -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    val instanceName = data.readString() ?: ""
                    benchStore.remove(instanceName)
                    reply?.writeNoException()
                    return true
                }

                RunnerProtocol.TX_RUN_MAIN -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    val className = data.readString() ?: ""
                    val args = data.createStringArrayList() ?: emptyList()
                    val engine = engineOrFailure()
                    val result = if (engine == null) {
                        InvocationResult.failure("No DEX loaded; compile project first")
                    } else {
                        engine.runMain(className, args.toTypedArray()) { event ->
                            terminalEvents.add(event)
                        }
                    }
                    reply?.let {
                        it.writeNoException()
                        RunnerProtocol.writeInvocationResult(it, result)
                    }
                    return true
                }

                RunnerProtocol.TX_SEND_STDIN -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    val line = data.readString() ?: ""
                    runnerEngine?.writeStdinLine(line)
                    reply?.writeNoException()
                    return true
                }

                RunnerProtocol.TX_DRAIN_TERMINAL_EVENTS -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    val drained = drainEvents()
                    reply?.let {
                        it.writeNoException()
                        RunnerProtocol.writeTerminalEvents(it, drained)
                    }
                    return true
                }

                RunnerProtocol.TX_RESET_VM -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    runnerEngine?.resetVm()
                    benchStore.clear()
                    terminalEvents.clear()
                    reply?.writeNoException()
                    return true
                }

                RunnerProtocol.TX_LIST_INSTANCES -> {
                    data.enforceInterface(RunnerProtocol.DESCRIPTOR)
                    val snapshot = benchStore.snapshot().mapValues { it.value.javaClass.name }
                    reply?.let {
                        it.writeNoException()
                        RunnerProtocol.writeStringMap(it, snapshot)
                    }
                    return true
                }
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun loadDex(dexBytes: ByteArray) {
        runnerEngine?.resetVm()
        benchStore.clear()
        terminalEvents.clear()
        if (dexBytes.isEmpty()) {
            runnerEngine = null
            return
        }
        val dexLoader = InMemoryDexClassLoader(
            ByteBuffer.wrap(dexBytes),
            IsolatedRunnerService::class.java.classLoader
        )
        runnerEngine = RunnerEngine(dexLoader, benchStore)
    }

    private fun engineOrFailure(): RunnerEngine? = runnerEngine

    private fun drainEvents(): List<TerminalEvent> {
        val drained = ArrayList<TerminalEvent>()
        while (true) {
            val next = terminalEvents.poll() ?: break
            drained.add(next)
        }
        return drained
    }
}
