package dev.bluej.android.ui.state

import dev.bluej.android.compiler.BuildPipeline
import dev.bluej.android.parser.JavaStructureParser
import dev.bluej.android.project.ProjectRepository
import dev.bluej.android.runner.InvocationResult
import dev.bluej.android.runner.StackFrameRef
import dev.bluej.android.runner.TerminalEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.Proxy
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

class BlueJViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // -------------------------------------------------------------------------
    // AC-16: IsolatedRunnerService in AndroidManifest.xml, InMemoryDexClassLoader,
    //        and RunnerClient PID-based Reset/Stop VM termination & rebind.
    // -------------------------------------------------------------------------

    @Test
    fun test_ac16_manifestDeclaresIsolatedRunnerService() {
        val manifestFile = locateRepoFile("app/src/main/AndroidManifest.xml", "src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest.xml must exist at ${manifestFile.absolutePath}", manifestFile.isFile)

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifestFile)
        val services = doc.getElementsByTagName("service")
        var foundService = false
        for (i in 0 until services.length) {
            val node = services.item(i)
            val attrs = node.attributes
            val name = attrs.getNamedItem("android:name")?.nodeValue ?: ""
            if (name == ".runner.IsolatedRunnerService" ||
                name == "dev.bluej.android.runner.IsolatedRunnerService"
            ) {
                foundService = true
                val exported = attrs.getNamedItem("android:exported")?.nodeValue
                val process = attrs.getNamedItem("android:process")?.nodeValue
                assertEquals("IsolatedRunnerService must have android:exported=\"false\"", "false", exported)
                assertEquals("IsolatedRunnerService must run in android:process=\":runner\"", ":runner", process)
            }
        }
        assertTrue(
            "AndroidManifest.xml must declare IsolatedRunnerService with android:exported=\"false\" and android:process=\":runner\"",
            foundService
        )
    }

    @Test
    fun test_ac16_runnerServiceUsesInMemoryDexClassLoaderAndClientTerminatesByPid() {
        val serviceClass = requireClass("dev.bluej.android.runner.IsolatedRunnerService")
        assertTrue(
            "IsolatedRunnerService must extend android.app.Service",
            android.app.Service::class.java.isAssignableFrom(serviceClass)
        )

        val serviceSource = locateRepoFile(
            "app/src/main/java/dev/bluej/android/runner/IsolatedRunnerService.kt",
            "src/main/java/dev/bluej/android/runner/IsolatedRunnerService.kt"
        )
        assertTrue("IsolatedRunnerService.kt must exist", serviceSource.isFile)
        val sourceText = serviceSource.readText(StandardCharsets.UTF_8)
        assertTrue(
            "IsolatedRunnerService must load DEX bytes via InMemoryDexClassLoader",
            sourceText.contains("InMemoryDexClassLoader")
        )
        assertTrue(
            "IsolatedRunnerService must report Process.myPid() on handshake",
            sourceText.contains("myPid")
        )

        val protocolClass = requireClass("dev.bluej.android.runner.RunnerProtocol")
        assertNotNull("RunnerProtocol must exist", protocolClass)

        val clientInterface = requireClass("dev.bluej.android.runner.RunnerClient")
        assertTrue("RunnerClient must be an interface for testability", clientInterface.isInterface)
        val methodNames = clientInterface.methods.map { it.name }.toSet()
        assertTrue("RunnerClient must expose resetVm", methodNames.contains("resetVm"))
        assertTrue(
            "RunnerClient must expose PID tracking (getRunnerPid / runnerPid)",
            methodNames.contains("getRunnerPid") || methodNames.contains("runnerPid")
        )
    }

    // -------------------------------------------------------------------------
    // AC-17: BlueJViewModel state transitions, diagram card sync (drag x/y,
    //        uncompiled status), Object Bench pills, Terminal I/O, stack jumps.
    // -------------------------------------------------------------------------

    @Test
    fun test_ac17_stateTransitionsAndDiagramCardSync() {
        val repoDir = tempFolder.newFolder("projects").toPath()
        val repo = ProjectRepository(repoDir)
        repo.createProject("Demo")

        val vm = createViewModel(repo, createFakeRunnerClient())
        invokeMethod(vm, "openProject", "Demo")

        val emptyState = readUiState(vm)
        assertEquals("Empty project must transition to Empty state", "Empty", readStatusName(emptyState))

        // Create a class -> Normal/uncompiled
        invokeMethod(vm, "createClass", "Counter", "class")
        val afterCreate = readUiState(vm)
        assertEquals("Project with a class must be in Normal state", "Normal", readStatusName(afterCreate))
        val createdCards = readList(afterCreate, "cards")
        assertEquals(1, createdCards.size)
        assertFalse("Newly created class card must start uncompiled", readBoolean(createdCards[0], "compiled"))

        // Drag card x/y and verify persistence to package.bluej
        invokeMethod(vm, "updateCardPosition", "Counter", 240, 180)
        val reopened = repo.openProject("Demo")
        val persistedCard = reopened.targets().first { it.name() == "Counter" }
        assertEquals(240, persistedCard.x())
        assertEquals(180, persistedCard.y())

        // Save valid source -> marks uncompiled, compile -> Normal + compiled=true
        val validJava = """
            public class Counter {
                private int count = 0;
                public Counter() {}
                public int inc() { count++; return count; }
                public static void main(String[] args) { System.out.println("ok"); }
            }
        """.trimIndent()
        invokeMethod(vm, "saveEditorSource", "Counter", validJava)
        invokeMethod(vm, "compileProject")
        val compiledState = readUiState(vm)
        assertEquals("Valid compile must result in Normal state", "Normal", readStatusName(compiledState))
        val compiledCard = readList(compiledState, "cards").first()
        assertTrue("Compiled card must have compiled=true", readBoolean(compiledCard, "compiled"))

        // Save broken source -> marks uncompiled, compile -> CompileError
        invokeMethod(vm, "saveEditorSource", "Counter", "public class Counter { broken }")
        val dirtyState = readUiState(vm)
        assertFalse(
            "Editing source must mark card uncompiled",
            readBoolean(readList(dirtyState, "cards").first(), "compiled")
        )
        invokeMethod(vm, "compileProject")
        val errorState = readUiState(vm)
        assertEquals("Invalid compile must transition to CompileError", "CompileError", readStatusName(errorState))
        assertTrue(
            "CompileError state must expose diagnostics",
            readList(errorState, "diagnostics").isNotEmpty()
        )
    }

    @Test
    fun test_ac17_objectBenchTerminalAndStackLinkJump() {
        val repoDir = tempFolder.newFolder("projects_ac17").toPath()
        val repo = ProjectRepository(repoDir)
        repo.createProject("App")

        val bench = mutableMapOf<String, String>()
        val terminalLog = mutableListOf<TerminalEvent>()
        val fakeRunner = createFakeRunnerClient(
            onInstantiate = { className, instanceName ->
                bench[instanceName] = className
                InvocationResult.successValue(className, instanceName)
            },
            onRemove = { instanceName -> bench.remove(instanceName) },
            onRunMain = { className ->
                terminalLog.add(TerminalEvent.stdout("Hello from $className"))
                terminalLog.add(
                    TerminalEvent(
                        TerminalEvent.Kind.STACK_FRAME,
                        "at $className.main($className.java:7)",
                        StackFrameRef(className, "main", "$className.java", 7)
                    )
                )
                InvocationResult.failure("java.lang.ArithmeticException: / by zero")
            },
            onStdin = { line ->
                terminalLog.add(TerminalEvent.stdinEcho(line))
            },
            onDrainEvents = {
                val copy = terminalLog.toList()
                terminalLog.clear()
                copy
            }
        )

        val vm = createViewModel(repo, fakeRunner)
        invokeMethod(vm, "openProject", "App")
        invokeMethod(vm, "createClass", "Greeter", "class")

        // Instantiate onto Object Bench, then remove
        invokeMethod(vm, "instantiateClass", "Greeter", "g1", emptyList<String>(), emptyList<String>())
        val withPill = readUiState(vm)
        assertEquals(1, readList(withPill, "objectBench").size)

        invokeMethod(vm, "removeBenchInstance", "g1")
        val afterRemove = readUiState(vm)
        assertEquals(0, readList(afterRemove, "objectBench").size)

        // Stream live stdin & clear terminal
        invokeMethod(vm, "sendStdin", "42")
        val afterStdin = readUiState(vm)
        assertTrue(
            "Terminal must record live stdin echo",
            readList(afterStdin, "terminalEvents").any {
                (it as TerminalEvent).kind() == TerminalEvent.Kind.STDIN_ECHO && it.text() == "42"
            }
        )
        invokeMethod(vm, "clearTerminal")
        assertTrue(
            "clearTerminal must empty terminal events",
            readList(readUiState(vm), "terminalEvents").isEmpty()
        )

        // RuntimeError & clickable stack-link jump
        invokeMethod(vm, "runMain", "Greeter", emptyList<String>())
        val runtimeErrorState = readUiState(vm)
        assertEquals("Uncaught exception must transition to RuntimeError", "RuntimeError", readStatusName(runtimeErrorState))

        val frame = StackFrameRef("Greeter", "main", "Greeter.java", 7)
        invokeMethod(vm, "jumpToStackFrame", frame)
        val jumpedState = readUiState(vm)
        assertEquals("Greeter.java", readStringOrNull(jumpedState, "activeFileName"))
        assertEquals(7, readIntOrNull(jumpedState, "editorTargetLine"))
    }

    // -------------------------------------------------------------------------
    // AC-18: SAF .zip import/export streams & inline input validation.
    // -------------------------------------------------------------------------

    @Test
    fun test_ac18_safZipExportAndImport() {
        val repoDir = tempFolder.newFolder("projects_zip").toPath()
        val repo = ProjectRepository(repoDir)
        repo.createProject("ExportMe")

        val vm = createViewModel(repo, createFakeRunnerClient())
        invokeMethod(vm, "openProject", "ExportMe")
        invokeMethod(vm, "createClass", "Helper", "class")

        val zipOut = ByteArrayOutputStream()
        invokeMethod(vm, "exportProjectZip", zipOut)
        val zipBytes = zipOut.toByteArray()
        assertTrue("Exported SAF zip must be non-empty", zipBytes.isNotEmpty())

        invokeMethod(vm, "importProjectZip", "ImportedCopy", ByteArrayInputStream(zipBytes))
        val imported = repo.openProject("ImportedCopy")
        assertTrue(
            "Imported project must contain Helper class",
            imported.targets().any { it.name() == "Helper" }
        )

        // Malicious zip-slip archive must not crash ViewModel
        val maliciousZip = ByteArrayOutputStream()
        ZipOutputStream(maliciousZip).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("bad".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }
        invokeMethod(vm, "importProjectZip", "BadZip", ByteArrayInputStream(maliciousZip.toByteArray()))
        val afterBadZip = readUiState(vm)
        assertNotNull(
            "Invalid zip import must expose an inline validation/error message without crashing",
            readStringOrNull(afterBadZip, "validationError")
        )
    }

    @Test
    fun test_ac18_inlineInputValidation() {
        val repoDir = tempFolder.newFolder("projects_val").toPath()
        val repo = ProjectRepository(repoDir)
        repo.createProject("ValProj")

        var runnerCalled = false
        val fakeRunner = createFakeRunnerClient(
            onInstantiate = { _, _ ->
                runnerCalled = true
                InvocationResult.successVoid()
            },
            onInvoke = { _, _ ->
                runnerCalled = true
                InvocationResult.successVoid()
            }
        )

        val vm = createViewModel(repo, fakeRunner)
        invokeMethod(vm, "openProject", "ValProj")

        // Invalid class identifier & reserved keyword
        invokeMethod(vm, "createClass", "123Invalid", "class")
        assertNotNull(
            "Invalid class name must produce inline validationError",
            readStringOrNull(readUiState(vm), "validationError")
        )
        assertTrue("Invalid class name must not create card", readList(readUiState(vm), "cards").isEmpty())

        invokeMethod(vm, "createClass", "class", "class")
        assertNotNull(
            "Reserved Java keyword must produce inline validationError",
            readStringOrNull(readUiState(vm), "validationError")
        )

        // Invalid constructor instance name / numeric parameter
        invokeMethod(vm, "instantiateClass", "Valid", "1badInstance", emptyList<String>(), emptyList<String>())
        assertNotNull(
            "Invalid instance name must produce inline validationError",
            readStringOrNull(readUiState(vm), "validationError")
        )
        assertFalse("Runner must not be called on invalid instance name", runnerCalled)

        invokeMethod(vm, "instantiateClass", "Valid", "v1", listOf("int"), listOf("notAnInt"))
        assertNotNull(
            "Invalid int constructor argument must produce inline validationError",
            readStringOrNull(readUiState(vm), "validationError")
        )
        assertFalse("Runner must not be called on invalid numeric constructor argument", runnerCalled)

        // Invalid method parameter
        invokeMethod(vm, "invokeMethod", "v1", "setCount", listOf("int"), listOf("abc"))
        assertNotNull(
            "Invalid int method argument must produce inline validationError",
            readStringOrNull(readUiState(vm), "validationError")
        )
        assertFalse("Runner must not be called on invalid numeric method argument", runnerCalled)
    }

    // -------------------------------------------------------------------------
    // Reflection helpers (allows compilation before T6 source files exist,
    // failing with AssertionError when classes/methods are missing).
    // -------------------------------------------------------------------------

    private fun locateRepoFile(vararg candidates: String): File {
        for (candidate in candidates) {
            val f = File(candidate)
            if (f.exists()) return f
        }
        return File(candidates.first())
    }

    private fun requireClass(fqcn: String): Class<*> {
        return try {
            Class.forName(fqcn)
        } catch (e: ClassNotFoundException) {
            fail("Missing required class: $fqcn")
            throw AssertionError(e)
        }
    }

    private fun createViewModel(repo: ProjectRepository, runnerClient: Any): Any {
        val vmClass = requireClass("dev.bluej.android.ui.state.BlueJViewModel")
        val stdlibStub = locateRepoFile(
            "app/build/generated/assets/stdlib/java-stdlib-stubs.jar",
            "build/generated/assets/stdlib/java-stdlib-stubs.jar"
        ).toPath()

        val ctor = vmClass.constructors.firstOrNull { it.parameterCount == 5 }
            ?: vmClass.constructors.firstOrNull()
            ?: run {
                fail("BlueJViewModel has no public constructor")
                throw AssertionError()
            }

        return try {
            when (ctor.parameterCount) {
                5 -> ctor.newInstance(repo, BuildPipeline(), JavaStructureParser(), runnerClient, stdlibStub)
                else -> {
                    fail("Expected BlueJViewModel constructor with 5 parameters (ProjectRepository, BuildPipeline, JavaStructureParser, RunnerClient, Path), found ${ctor.parameterCount}")
                    throw AssertionError()
                }
            }
        } catch (e: Throwable) {
            fail("Failed to construct BlueJViewModel: ${e.message}")
            throw AssertionError(e)
        }
    }

    private fun createFakeRunnerClient(
        onInstantiate: (String, String) -> InvocationResult = { cls, inst -> InvocationResult.successValue(cls, inst) },
        onInvoke: (String, String) -> InvocationResult = { _, _ -> InvocationResult.successVoid() },
        onRemove: (String) -> Unit = {},
        onRunMain: (String) -> InvocationResult = { InvocationResult.successVoid() },
        onStdin: (String) -> Unit = {},
        onDrainEvents: () -> List<TerminalEvent> = { emptyList() }
    ): Any {
        val clientInterface = requireClass("dev.bluej.android.runner.RunnerClient")
        return Proxy.newProxyInstance(
            clientInterface.classLoader,
            arrayOf(clientInterface)
        ) { _, method, args ->
            when (method.name) {
                "getRunnerPid", "runnerPid" -> 12345
                "loadDex" -> Unit
                "instantiate" -> onInstantiate(args[0] as String, args[1] as String)
                "invokeMethod" -> onInvoke(args[0] as String, args[1] as String)
                "removeInstance" -> {
                    onRemove(args[0] as String)
                    Unit
                }
                "runMain" -> onRunMain(args[0] as String)
                "sendStdin" -> {
                    onStdin(args[0] as String)
                    Unit
                }
                "drainTerminalEvents" -> onDrainEvents()
                "resetVm" -> Unit
                "listInstances" -> emptyMap<String, String>()
                else -> null
            }
        }
    }

    private fun invokeMethod(target: Any, name: String, vararg args: Any?): Any? {
        val method = target.javaClass.methods.firstOrNull { m ->
            m.name == name && m.parameterCount == args.size
        } ?: run {
            fail("Missing method ${target.javaClass.simpleName}.$name(${args.size} args)")
            throw AssertionError()
        }
        return try {
            method.invoke(target, *args)
        } catch (e: java.lang.reflect.InvocationTargetException) {
            throw e.targetException
        }
    }

    private fun readUiState(vm: Any): Any {
        val getter = vm.javaClass.methods.firstOrNull { it.name == "getUiState" }
            ?: run {
                fail("BlueJViewModel must expose uiState (StateFlow<BlueJUiState>)")
                throw AssertionError()
            }
        val stateFlow = getter.invoke(vm)!!
        val valueGetter = stateFlow.javaClass.methods.firstOrNull { it.name == "getValue" }
            ?: run {
                fail("uiState must expose getValue()")
                throw AssertionError()
            }
        return valueGetter.invoke(stateFlow)!!
    }

    private fun readProperty(target: Any, propName: String): Any? {
        val capitalized = propName.replaceFirstChar { it.uppercaseChar() }
        val getter = target.javaClass.methods.firstOrNull {
            it.name == "get$capitalized" || it.name == propName
        } ?: run {
            fail("Missing property $propName on ${target.javaClass.simpleName}")
            throw AssertionError()
        }
        return getter.invoke(target)
    }

    private fun readStatusName(uiState: Any): String = readProperty(uiState, "status").toString()
    private fun readList(target: Any, propName: String): List<Any> {
        @Suppress("UNCHECKED_CAST")
        return readProperty(target, propName) as List<Any>
    }
    private fun readBoolean(target: Any, propName: String): Boolean = readProperty(target, propName) as Boolean
    private fun readStringOrNull(target: Any, propName: String): String? = readProperty(target, propName) as String?
    private fun readIntOrNull(target: Any, propName: String): Int? = readProperty(target, propName) as Int?
}
