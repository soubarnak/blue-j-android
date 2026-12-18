package dev.bluej.android.runner

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Testable client abstraction for communicating with the isolated `:runner` VM process.
 */
interface RunnerClient {

    /**
     * OS process ID of the bound `:runner` process, or `0` if not currently bound.
     */
    val runnerPid: Int

    fun loadDex(dexBytes: ByteArray)

    fun instantiate(className: String, instanceName: String, args: List<String>): InvocationResult

    fun invokeMethod(instanceName: String, methodName: String, args: List<String>): InvocationResult

    fun removeInstance(instanceName: String)

    fun runMain(className: String, args: List<String>): InvocationResult

    fun sendStdin(line: String)

    fun drainTerminalEvents(): List<TerminalEvent>

    fun resetVm()

    fun listInstances(): Map<String, String>
}

/**
 * Binder-backed [RunnerClient] that binds [IsolatedRunnerService] in the `:runner` process
 * and supports hard PID-based termination + rebinding via [Process.killProcess] on [resetVm].
 */
class AndroidRunnerClient(
    private val context: Context
) : RunnerClient {

    private val lock = Any()

    @Volatile
    private var remoteBinder: IBinder? = null

    @Volatile
    private var boundPid: Int = 0

    @Volatile
    private var connectLatch = CountDownLatch(1)

    private var isBound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            synchronized(lock) {
                remoteBinder = service
                boundPid = if (service != null) queryRunnerPid(service) else 0
                connectLatch.countDown()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            synchronized(lock) {
                remoteBinder = null
                boundPid = 0
                connectLatch = CountDownLatch(1)
            }
        }
    }

    override val runnerPid: Int
        get() = boundPid

    fun bind() {
        synchronized(lock) {
            if (isBound && remoteBinder != null) return
            connectLatch = CountDownLatch(1)
            val intent = Intent(context, IsolatedRunnerService::class.java)
            isBound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }
    }

    fun unbind() {
        synchronized(lock) {
            if (isBound) {
                runCatching { context.unbindService(connection) }
                isBound = false
            }
            remoteBinder = null
            boundPid = 0
        }
    }

    override fun loadDex(dexBytes: ByteArray) {
        val binder = ensureBoundBinder()
            ?: throw IllegalStateException("Runner service did not connect")
        transactUnitWithBinder(binder, RunnerProtocol.TX_LOAD_DEX) { data ->
            data.writeByteArray(dexBytes)
        }
    }

    override fun instantiate(
        className: String,
        instanceName: String,
        args: List<String>
    ): InvocationResult {
        return transactInvocation(RunnerProtocol.TX_INSTANTIATE) { data ->
            data.writeString(className)
            data.writeString(instanceName)
            data.writeStringList(args)
        }
    }

    override fun invokeMethod(
        instanceName: String,
        methodName: String,
        args: List<String>
    ): InvocationResult {
        return transactInvocation(RunnerProtocol.TX_INVOKE_METHOD) { data ->
            data.writeString(instanceName)
            data.writeString(methodName)
            data.writeStringList(args)
        }
    }

    override fun removeInstance(instanceName: String) {
        transactUnit(RunnerProtocol.TX_REMOVE_INSTANCE) { data ->
            data.writeString(instanceName)
        }
    }

    override fun runMain(className: String, args: List<String>): InvocationResult {
        return transactInvocation(RunnerProtocol.TX_RUN_MAIN) { data ->
            data.writeString(className)
            data.writeStringList(args)
        }
    }

    override fun sendStdin(line: String) {
        transactUnit(RunnerProtocol.TX_SEND_STDIN) { data ->
            data.writeString(line)
        }
    }

    override fun drainTerminalEvents(): List<TerminalEvent> {
        val binder = ensureBoundBinder() ?: return emptyList()
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(RunnerProtocol.DESCRIPTOR)
            binder.transact(RunnerProtocol.TX_DRAIN_TERMINAL_EVENTS, data, reply, 0)
            reply.readException()
            RunnerProtocol.readTerminalEvents(reply)
        } catch (_: Exception) {
            emptyList()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    override fun resetVm() {
        val pidToKill = boundPid
        runCatching {
            remoteBinder?.let { binder ->
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeInterfaceToken(RunnerProtocol.DESCRIPTOR)
                    binder.transact(RunnerProtocol.TX_RESET_VM, data, reply, 0)
                    reply.readException()
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
        }
        unbind()
        if (pidToKill > 0 && pidToKill != Process.myPid()) {
            Process.killProcess(pidToKill)
        }
        bind()
    }

    override fun listInstances(): Map<String, String> {
        val binder = ensureBoundBinder() ?: return emptyMap()
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(RunnerProtocol.DESCRIPTOR)
            binder.transact(RunnerProtocol.TX_LIST_INSTANCES, data, reply, 0)
            reply.readException()
            RunnerProtocol.readStringMap(reply)
        } catch (_: Exception) {
            emptyMap()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun ensureBoundBinder(): IBinder? {
        remoteBinder?.let { return it }
        bind()
        connectLatch.await(BIND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        return remoteBinder
    }

    private fun queryRunnerPid(binder: IBinder): Int {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(RunnerProtocol.DESCRIPTOR)
            binder.transact(RunnerProtocol.TX_HANDSHAKE, data, reply, 0)
            reply.readException()
            reply.readInt()
        } catch (_: Exception) {
            0
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactUnit(code: Int, writePayload: (Parcel) -> Unit) {
        val binder = ensureBoundBinder() ?: return
        transactUnitWithBinder(binder, code, writePayload)
    }

    private fun transactUnitWithBinder(binder: IBinder, code: Int, writePayload: (Parcel) -> Unit) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(RunnerProtocol.DESCRIPTOR)
            writePayload(data)
            binder.transact(code, data, reply, 0)
            reply.readException()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactInvocation(code: Int, writePayload: (Parcel) -> Unit): InvocationResult {
        val binder = ensureBoundBinder()
            ?: return InvocationResult.failure("Runner service is not connected")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(RunnerProtocol.DESCRIPTOR)
            writePayload(data)
            binder.transact(code, data, reply, 0)
            reply.readException()
            RunnerProtocol.readInvocationResult(reply)
        } catch (e: Exception) {
            InvocationResult.failure("Runner IPC failed: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private companion object {
        const val BIND_TIMEOUT_SECONDS = 5L
    }
}
