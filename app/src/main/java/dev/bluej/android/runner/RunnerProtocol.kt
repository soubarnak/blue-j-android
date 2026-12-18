package dev.bluej.android.runner

import android.os.IBinder
import android.os.Parcel

/**
 * Binder IPC contract and Parcel serialization helpers between the main app process
 * and [IsolatedRunnerService] running in the `:runner` process.
 */
object RunnerProtocol {

    const val DESCRIPTOR: String = "dev.bluej.android.runner.IRunnerService"

    const val TX_HANDSHAKE: Int = IBinder.FIRST_CALL_TRANSACTION + 0
    const val TX_LOAD_DEX: Int = IBinder.FIRST_CALL_TRANSACTION + 1
    const val TX_INSTANTIATE: Int = IBinder.FIRST_CALL_TRANSACTION + 2
    const val TX_INVOKE_METHOD: Int = IBinder.FIRST_CALL_TRANSACTION + 3
    const val TX_REMOVE_INSTANCE: Int = IBinder.FIRST_CALL_TRANSACTION + 4
    const val TX_RUN_MAIN: Int = IBinder.FIRST_CALL_TRANSACTION + 5
    const val TX_SEND_STDIN: Int = IBinder.FIRST_CALL_TRANSACTION + 6
    const val TX_DRAIN_TERMINAL_EVENTS: Int = IBinder.FIRST_CALL_TRANSACTION + 7
    const val TX_RESET_VM: Int = IBinder.FIRST_CALL_TRANSACTION + 8
    const val TX_LIST_INSTANCES: Int = IBinder.FIRST_CALL_TRANSACTION + 9

    internal fun writeInvocationResult(reply: Parcel, result: InvocationResult) {
        reply.writeInt(if (result.success()) 1 else 0)
        reply.writeString(result.returnType())
        reply.writeString(result.formattedValue())
        reply.writeString(result.errorMessage())
    }

    internal fun readInvocationResult(reply: Parcel): InvocationResult {
        val success = reply.readInt() != 0
        val returnType = reply.readString()
        val formattedValue = reply.readString()
        val errorMessage = reply.readString()
        return InvocationResult(success, returnType, formattedValue, errorMessage)
    }

    internal fun writeTerminalEvents(reply: Parcel, events: List<TerminalEvent>) {
        reply.writeInt(events.size)
        for (event in events) {
            reply.writeString(event.kind().name)
            reply.writeString(event.text())
            val frame = event.stackFrame()
            if (frame == null) {
                reply.writeInt(0)
            } else {
                reply.writeInt(1)
                reply.writeString(frame.className())
                reply.writeString(frame.methodName())
                reply.writeString(frame.fileName())
                reply.writeInt(frame.lineNumber())
            }
        }
    }

    internal fun readTerminalEvents(reply: Parcel): List<TerminalEvent> {
        val count = reply.readInt()
        if (count <= 0) return emptyList()
        val events = ArrayList<TerminalEvent>(count)
        repeat(count) {
            val kindName = reply.readString() ?: TerminalEvent.Kind.STDOUT.name
            val kind = TerminalEvent.Kind.valueOf(kindName)
            val text = reply.readString() ?: ""
            val hasFrame = reply.readInt() != 0
            val frame = if (hasFrame) {
                StackFrameRef(
                    reply.readString() ?: "",
                    reply.readString() ?: "",
                    reply.readString() ?: "",
                    reply.readInt()
                )
            } else {
                null
            }
            events.add(TerminalEvent(kind, text, frame))
        }
        return events
    }

    internal fun writeStringMap(reply: Parcel, map: Map<String, String>) {
        reply.writeInt(map.size)
        for ((k, v) in map) {
            reply.writeString(k)
            reply.writeString(v)
        }
    }

    internal fun readStringMap(reply: Parcel): Map<String, String> {
        val count = reply.readInt()
        if (count <= 0) return emptyMap()
        val result = LinkedHashMap<String, String>(count)
        repeat(count) {
            val k = reply.readString() ?: ""
            val v = reply.readString() ?: ""
            result[k] = v
        }
        return result
    }
}
