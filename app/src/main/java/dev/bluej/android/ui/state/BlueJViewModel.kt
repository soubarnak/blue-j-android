package dev.bluej.android.ui.state

import androidx.lifecycle.ViewModel
import dev.bluej.android.compiler.BuildPipeline
import dev.bluej.android.compiler.CompileDiagnostic
import dev.bluej.android.parser.ClassMetadata
import dev.bluej.android.parser.JavaStructureParser
import dev.bluej.android.project.BlueJProject
import dev.bluej.android.project.ClassCardModel
import dev.bluej.android.project.PackageBluejCodec
import dev.bluej.android.project.ProjectRepository
import dev.bluej.android.project.ProjectZipCodec
import dev.bluej.android.runner.InvocationResult
import dev.bluej.android.runner.RunnerClient
import dev.bluej.android.runner.StackFrameRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Orchestrates project lifecycle, ECJ/D8 compilation, `:runner` VM execution,
 * Object Bench state, Terminal I/O, and SAF `.zip` import/export.
 */
class BlueJViewModel(
    private val repository: ProjectRepository,
    private val buildPipeline: BuildPipeline,
    private val structureParser: JavaStructureParser,
    private val runnerClient: RunnerClient,
    private val stdlibStubJar: Path
) : ViewModel() {

    private val _uiState = MutableStateFlow(BlueJUiState())
    val uiState: StateFlow<BlueJUiState> = PublicStateFlow(_uiState)

    private val zipCodec = ProjectZipCodec()
    private var currentProject: BlueJProject? = null

    fun openProject(projectName: String) {
        val project = try {
            repository.openProject(projectName)
        } catch (e: Exception) {
            setValidationError(e.message ?: "Failed to open project '$projectName'")
            return
        }
        currentProject = project
        val cards = project.targets().map { target ->
            buildCardUiState(project.rootDir(), target, compiled = false, errorCount = 0)
        }
        val firstFileName = cards.firstOrNull()?.let { "${it.name}.java" }
        val firstContent = firstFileName?.let { readSourceOrEmpty(project.rootDir().resolve(it)) } ?: ""
        _uiState.value = BlueJUiState(
            status = if (cards.isEmpty()) ProjectStatus.Empty else ProjectStatus.Normal,
            projectName = project.name(),
            availableProjects = repository.listProjects().map { it.name() },
            cards = cards,
            activeFileName = firstFileName,
            editorContent = firstContent,
            statusMessage = if (cards.isEmpty()) "No classes in this project" else "Project '${project.name()}' loaded"
        )
    }

    fun createClass(className: String, kind: String) {
        val project = currentProject ?: run {
            setValidationError("No project is currently open")
            return
        }
        if (!ProjectRepository.isValidJavaIdentifier(className)) {
            setValidationError("'$className' is not a valid Java class identifier")
            return
        }
        val targetType = normalizeTargetType(kind)
        val created = try {
            repository.createClass(project.name(), className, targetType)
        } catch (e: Exception) {
            setValidationError(e.message ?: "Failed to create class '$className'")
            return
        }

        if (targetType == "UnitTestTarget") {
            val javaFile = project.rootDir().resolve("$className.java")
            val unitTestSource = "public class $className {\n    public $className() {}\n    public void setUp() {}\n    public void tearDown() {}\n}\n"
            Files.write(javaFile, unitTestSource.toByteArray(StandardCharsets.UTF_8))
        }

        currentProject = repository.openProject(project.name())
        val newCard = buildCardUiState(project.rootDir(), created, compiled = false, errorCount = 0)
        val sourceContent = readSourceOrEmpty(project.rootDir().resolve("$className.java"))

        _uiState.update { state ->
            state.copy(
                status = ProjectStatus.Normal,
                cards = state.cards + newCard,
                activeFileName = "$className.java",
                editorContent = sourceContent,
                editorTargetLine = null,
                validationError = null,
                statusMessage = "Created $className"
            )
        }
    }

    fun updateCardPosition(className: String, x: Int, y: Int) {
        val project = currentProject ?: return
        val packageFile = project.rootDir().resolve("package.bluej")
        if (!Files.isRegularFile(packageFile)) return

        val parsed = PackageBluejCodec.parse(String(Files.readAllBytes(packageFile), StandardCharsets.UTF_8))
        val updatedTargets = parsed.targets().map { target ->
            if (target.name() == className) {
                ClassCardModel(
                    target.name(),
                    target.type(),
                    x,
                    y,
                    target.width(),
                    target.height(),
                    target.extraProperties()
                )
            } else {
                target
            }
        }
        val updatedPackage = PackageBluejCodec.PackageFile(updatedTargets, parsed.extraProperties())
        Files.write(packageFile, PackageBluejCodec.serialize(updatedPackage).toByteArray(StandardCharsets.UTF_8))
        currentProject = repository.openProject(project.name())

        _uiState.update { state ->
            state.copy(
                cards = state.cards.map { card ->
                    if (card.name == className) card.copy(x = x, y = y) else card
                }
            )
        }
    }

    fun saveEditorSource(className: String, source: String) {
        val project = currentProject ?: run {
            setValidationError("No project is currently open")
            return
        }
        val javaFile = project.rootDir().resolve("$className.java")
        Files.write(javaFile, source.toByteArray(StandardCharsets.UTF_8))
        val parsed = parseClassMetadata(className, source)

        _uiState.update { state ->
            val updatedCards = state.cards.map { card ->
                if (card.name == className) {
                    card.copy(
                        compiled = false,
                        hasMainMethod = parsed?.hasMainMethod ?: card.hasMainMethod,
                        constructors = parsed?.constructors ?: card.constructors,
                        methods = parsed?.methods ?: card.methods,
                        dependencies = parsed?.dependencies ?: card.dependencies
                    )
                } else {
                    card
                }
            }
            state.copy(
                cards = updatedCards,
                activeFileName = "$className.java",
                editorContent = source,
                validationError = null
            )
        }
    }

    fun compileProject() {
        val project = currentProject ?: run {
            setValidationError("No project is currently open")
            return
        }
        val reopened = repository.openProject(project.name())
        currentProject = reopened

        val sourceFiles = reopened.targets()
            .map { reopened.rootDir().resolve("${it.name()}.java") }
            .filter { Files.isRegularFile(it) }

        if (sourceFiles.isEmpty()) {
            _uiState.update { state ->
                state.copy(
                    status = ProjectStatus.Empty,
                    diagnostics = emptyList(),
                    validationError = null,
                    statusMessage = "No classes in this project"
                )
            }
            return
        }

        _uiState.update { state ->
            state.copy(
                status = ProjectStatus.Compiling,
                diagnostics = emptyList(),
                validationError = null,
                statusMessage = "Compiling with ECJ & D8..."
            )
        }

        val classesDir = reopened.rootDir().resolve(".bluej-build/classes")
        clearDirectory(classesDir)
        Files.createDirectories(classesDir)

        val compileResult = buildPipeline.compile(sourceFiles, classesDir, stdlibStubJar, emptyList())
        if (compileResult.success()) {
            val dexBytes = buildPipeline.toDex(compileResult.classFiles(), stdlibStubJar)
            runnerClient.loadDex(dexBytes)
            _uiState.update { state ->
                state.copy(
                    status = ProjectStatus.Normal,
                    cards = state.cards.map { it.copy(compiled = true, errorCount = 0) },
                    diagnostics = emptyList(),
                    objectBench = emptyList(),
                    validationError = null,
                    statusMessage = "Compilation succeeded"
                )
            }
        } else {
            val diagnostics = compileResult.diagnostics()
            val errorCounts = countDiagnosticsByClass(diagnostics)
            _uiState.update { state ->
                state.copy(
                    status = ProjectStatus.CompileError,
                    cards = state.cards.map { card ->
                        val count = errorCounts[card.name] ?: 0
                        card.copy(compiled = count == 0 && card.compiled, errorCount = count)
                    },
                    diagnostics = diagnostics,
                    statusMessage = "${diagnostics.size} compile error(s)"
                )
            }
        }
    }

    fun instantiateClass(
        className: String,
        instanceName: String,
        paramTypes: List<String>,
        rawArgs: List<String>
    ) {
        if (!ProjectRepository.isValidJavaIdentifier(className)) {
            setValidationError("Invalid class identifier: '$className'")
            return
        }
        if (!ProjectRepository.isValidJavaIdentifier(instanceName)) {
            setValidationError("Invalid instance identifier: '$instanceName'")
            return
        }
        val argError = validateParameters(paramTypes, rawArgs)
        if (argError != null) {
            setValidationError(argError)
            return
        }

        val result = runnerClient.instantiate(className, instanceName, rawArgs)
        val events = runnerClient.drainTerminalEvents()
        _uiState.update { state ->
            if (result.success()) {
                val updatedBench = state.objectBench.filterNot { it.instanceName == instanceName } +
                    ObjectBenchPill(instanceName, className)
                state.copy(
                    objectBench = updatedBench,
                    terminalEvents = state.terminalEvents + events,
                    lastInvocationResult = result,
                    validationError = null,
                    status = ProjectStatus.Normal
                )
            } else {
                state.copy(
                    status = ProjectStatus.RuntimeError,
                    terminalEvents = state.terminalEvents + events,
                    lastInvocationResult = result,
                    validationError = null,
                    statusMessage = result.errorMessage() ?: "Instantiation failed"
                )
            }
        }
    }

    fun invokeMethod(
        instanceName: String,
        methodName: String,
        paramTypes: List<String>,
        rawArgs: List<String>
    ) {
        if (!ProjectRepository.isValidJavaIdentifier(instanceName)) {
            setValidationError("Invalid instance identifier: '$instanceName'")
            return
        }
        if (!ProjectRepository.isValidJavaIdentifier(methodName)) {
            setValidationError("Invalid method identifier: '$methodName'")
            return
        }
        val argError = validateParameters(paramTypes, rawArgs)
        if (argError != null) {
            setValidationError(argError)
            return
        }

        val result = runnerClient.invokeMethod(instanceName, methodName, rawArgs)
        val events = runnerClient.drainTerminalEvents()
        _uiState.update { state ->
            state.copy(
                status = if (result.success()) state.status else ProjectStatus.RuntimeError,
                terminalEvents = state.terminalEvents + events,
                lastInvocationResult = result,
                validationError = null,
                statusMessage = if (result.success()) state.statusMessage else (result.errorMessage() ?: "Invocation failed")
            )
        }
    }

    fun removeBenchInstance(instanceName: String) {
        runnerClient.removeInstance(instanceName)
        _uiState.update { state ->
            state.copy(objectBench = state.objectBench.filterNot { it.instanceName == instanceName })
        }
    }

    fun sendStdin(line: String) {
        runnerClient.sendStdin(line)
        val events = runnerClient.drainTerminalEvents()
        if (events.isNotEmpty()) {
            _uiState.update { state ->
                state.copy(terminalEvents = state.terminalEvents + events)
            }
        }
    }

    fun clearTerminal() {
        _uiState.update { state ->
            state.copy(terminalEvents = emptyList())
        }
    }

    fun runMain(className: String, args: List<String>) {
        if (!ProjectRepository.isValidJavaIdentifier(className)) {
            setValidationError("Invalid class identifier: '$className'")
            return
        }
        val result = runnerClient.runMain(className, args)
        val events = runnerClient.drainTerminalEvents()
        _uiState.update { state ->
            state.copy(
                status = if (result.success()) ProjectStatus.Normal else ProjectStatus.RuntimeError,
                terminalEvents = state.terminalEvents + events,
                lastInvocationResult = result,
                validationError = null,
                statusMessage = if (result.success()) "Execution finished" else (result.errorMessage() ?: "Runtime error")
            )
        }
    }

    fun resetVm() {
        runnerClient.resetVm()
        _uiState.update { state ->
            state.copy(
                status = if (state.cards.isEmpty()) ProjectStatus.Empty else ProjectStatus.Normal,
                objectBench = emptyList(),
                validationError = null,
                statusMessage = "VM reset"
            )
        }
    }

    fun jumpToStackFrame(frame: StackFrameRef) {
        val fileName = frame.fileName().ifBlank { "${frame.className()}.java" }
        val targetLine = frame.lineNumber().takeIf { it > 0 }
        val content = currentProject?.rootDir()?.resolve(fileName)?.let { readSourceOrEmpty(it) }
        _uiState.update { state ->
            state.copy(
                activeFileName = fileName,
                editorTargetLine = targetLine,
                editorContent = content ?: state.editorContent
            )
        }
    }

    fun exportProjectZip(outputStream: OutputStream) {
        val project = currentProject ?: run {
            setValidationError("No project is currently open")
            return
        }
        try {
            zipCodec.exportProject(project.rootDir(), outputStream)
            _uiState.update { it.copy(validationError = null, statusMessage = "Exported ${project.name()}.zip") }
        } catch (e: Exception) {
            setValidationError(e.message ?: "Failed to export project archive")
        }
    }

    fun importProjectZip(projectName: String, inputStream: InputStream) {
        if (projectName.isBlank()) {
            setValidationError("Project name must not be blank")
            return
        }
        val created = try {
            repository.createProject(projectName)
        } catch (e: Exception) {
            setValidationError(e.message ?: "Failed to create project '$projectName'")
            return
        }

        try {
            zipCodec.importProject(inputStream, created.rootDir())
            _uiState.update { state ->
                state.copy(
                    availableProjects = repository.listProjects().map { it.name() },
                    validationError = null,
                    statusMessage = "Imported '$projectName'"
                )
            }
        } catch (e: Exception) {
            runCatching { repository.deleteProject(projectName) }
            setValidationError(e.message ?: "Invalid project archive")
        }
    }

    fun clearValidationError() {
        _uiState.update { it.copy(validationError = null) }
    }

    private fun setValidationError(message: String) {
        _uiState.update { it.copy(validationError = message) }
    }

    private fun buildCardUiState(
        projectDir: Path,
        target: ClassCardModel,
        compiled: Boolean,
        errorCount: Int
    ): DiagramCardUiState {
        val source = readSourceOrEmpty(projectDir.resolve("${target.name()}.java"))
        val metadata = parseClassMetadata(target.name(), source)
        return DiagramCardUiState(
            name = target.name(),
            type = target.type(),
            x = target.x(),
            y = target.y(),
            width = target.width(),
            height = target.height(),
            compiled = compiled,
            errorCount = errorCount,
            hasMainMethod = metadata?.hasMainMethod ?: false,
            constructors = metadata?.constructors ?: emptyList(),
            methods = metadata?.methods ?: emptyList(),
            dependencies = metadata?.dependencies ?: emptyList()
        )
    }

    private fun parseClassMetadata(className: String, source: String): ClassMetadata? {
        if (source.isBlank()) return null
        val parsed = structureParser.parse(source)
        return parsed.firstOrNull { it.name() == className } ?: parsed.firstOrNull()
    }

    private fun readSourceOrEmpty(file: Path): String {
        return if (Files.isRegularFile(file)) {
            String(Files.readAllBytes(file), StandardCharsets.UTF_8)
        } else {
            ""
        }
    }

    private fun normalizeTargetType(kind: String): String {
        return when (kind.trim().lowercase()) {
            "interface", "interfacetarget" -> "InterfaceTarget"
            "unittest", "unit_test", "unit test", "unittesttarget" -> "UnitTestTarget"
            "enum", "enumtarget" -> "EnumTarget"
            else -> "ClassTarget"
        }
    }

    private fun validateParameters(paramTypes: List<String>, rawArgs: List<String>): String? {
        if (paramTypes.size != rawArgs.size) {
            return "Expected ${paramTypes.size} argument(s), got ${rawArgs.size}"
        }
        for (i in paramTypes.indices) {
            val type = paramTypes[i].trim()
            val raw = rawArgs[i].trim()
            val error = validateTypedArgument(type, raw)
            if (error != null) return error
        }
        return null
    }

    private fun validateTypedArgument(type: String, raw: String): String? {
        return when (type) {
            "int", "java.lang.Integer" ->
                if (raw.toIntOrNull() == null) "Invalid int value: '$raw'" else null
            "long", "java.lang.Long" ->
                if (raw.removeSuffix("L").removeSuffix("l").toLongOrNull() == null) "Invalid long value: '$raw'" else null
            "short", "java.lang.Short" ->
                if (raw.toShortOrNull() == null) "Invalid short value: '$raw'" else null
            "byte", "java.lang.Byte" ->
                if (raw.toByteOrNull() == null) "Invalid byte value: '$raw'" else null
            "double", "java.lang.Double" ->
                if (raw.toDoubleOrNull() == null) "Invalid double value: '$raw'" else null
            "float", "java.lang.Float" ->
                if (raw.toFloatOrNull() == null) "Invalid float value: '$raw'" else null
            "boolean", "java.lang.Boolean" ->
                if (raw != "true" && raw != "false") "Invalid boolean value: '$raw'" else null
            "char", "java.lang.Character" ->
                if (raw.length != 1) "Invalid char value: '$raw'" else null
            else -> null
        }
    }

    private fun countDiagnosticsByClass(diagnostics: List<CompileDiagnostic>): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        for (diagnostic in diagnostics) {
            val fileName = Paths.get(diagnostic.filePath()).fileName?.toString() ?: continue
            val className = fileName.removeSuffix(".java")
            counts[className] = (counts[className] ?: 0) + 1
        }
        return counts
    }

    private fun clearDirectory(dir: Path) {
        if (!Files.exists(dir)) return
        Files.walk(dir).use { walk ->
            walk.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    /**
     * Public [StateFlow] delegating wrapper so reflective `getValue()` access works cleanly.
     */
    class PublicStateFlow<T>(private val delegate: StateFlow<T>) : StateFlow<T> by delegate
}
