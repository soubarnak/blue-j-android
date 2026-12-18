package dev.bluej.android

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bluej.android.compiler.BuildPipeline
import dev.bluej.android.compiler.CompileDiagnostic
import dev.bluej.android.parser.DependencyEdge
import dev.bluej.android.parser.JavaStructureParser
import dev.bluej.android.parser.MemberSignature
import dev.bluej.android.project.BlueJProject
import dev.bluej.android.project.ProjectRepository
import dev.bluej.android.project.ProjectZipCodec
import dev.bluej.android.runner.AndroidRunnerClient
import dev.bluej.android.runner.InvocationResult
import dev.bluej.android.runner.RunnerClient
import dev.bluej.android.runner.TerminalEvent
import dev.bluej.android.ui.diagram.BlueJColors
import dev.bluej.android.ui.diagram.ClassActionSheet
import dev.bluej.android.ui.diagram.ClassCardUiState
import dev.bluej.android.ui.diagram.ClassDiagramScreen
import dev.bluej.android.ui.diagram.CompileStatus
import dev.bluej.android.ui.diagram.ConstructorParameterDialog
import dev.bluej.android.ui.diagram.MethodResultDialog
import dev.bluej.android.ui.diagram.NewClassDialog
import dev.bluej.android.ui.diagram.ObjectBenchTray
import dev.bluej.android.ui.diagram.ObjectInstanceUi
import dev.bluej.android.ui.diagram.ObjectMethodSheet
import dev.bluej.android.ui.editor.JavaEditorScreen
import dev.bluej.android.ui.projects.ProjectsScreen
import dev.bluej.android.ui.terminal.TerminalScreen
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

enum class PrimaryPane {
    Diagram,
    Editor,
    Terminal,
    Projects
}

enum class SecondaryPane {
    Editor,
    Terminal,
    Projects
}

class MainActivity : ComponentActivity() {

    private val backgroundExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private lateinit var projectRepository: ProjectRepository
    private val zipCodec = ProjectZipCodec()
    private val structureParser = JavaStructureParser()
    private val buildPipeline = BuildPipeline()
    private lateinit var runnerClient: AndroidRunnerClient

    private var projects by mutableStateOf<List<BlueJProject>>(emptyList())
    private var activeProjectName by mutableStateOf("HelloBlueJ")
    private var cards by mutableStateOf<List<ClassCardUiState>>(emptyList())
    private var edges by mutableStateOf<List<DependencyEdge>>(emptyList())
    private var selectedClassName by mutableStateOf<String?>(null)
    private var openEditorClassName by mutableStateOf<String?>(null)
    private var editorText by mutableStateOf("")
    private var editorTargetLine by mutableStateOf<Int?>(null)
    private var diagnostics by mutableStateOf<List<CompileDiagnostic>>(emptyList())
    private var isCompiling by mutableStateOf(false)
    private var statusMessage by mutableStateOf("Ready")
    private val benchInstances = mutableStateListOf<ObjectInstanceUi>()
    private val terminalEvents = mutableStateListOf<TerminalEvent>()

    private val importZipLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importProjectFromUri(uri)
    }

    private val exportZipLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) exportProjectToUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val projectsRoot = File(filesDir, "bluej_projects").toPath()
        projectRepository = ProjectRepository(projectsRoot)
        runnerClient = AndroidRunnerClient(applicationContext)
        runnerClient.bind()
        initializeProjects()

        setContent {
            MaterialTheme {
                BlueJAppRoot()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { runnerClient.unbind() }
        backgroundExecutor.shutdownNow()
    }

    private fun initializeProjects() {
        var existing = projectRepository.listProjects()
        if (existing.isEmpty()) {
            val created = projectRepository.createProject("HelloBlueJ")
            projectRepository.createClass(created.name(), "Calculator", "ClassTarget")
            val calcFile = created.rootDir().resolve("Calculator.java")
            calcFile.toFile().writeText(
                """
                public class Calculator {
                    public int add(int a, int b) {
                        return a + b;
                    }

                    public static void main(String[] args) {
                        Calculator calc = new Calculator();
                        System.out.println("2 + 3 = " + calc.add(2, 3));
                    }
                }
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )
            existing = projectRepository.listProjects()
        }
        projects = existing
        openProjectByName(existing.first().name())
    }

    private fun openProjectByName(name: String) {
        val project = projectRepository.openProject(name)
        activeProjectName = project.name()
        projects = projectRepository.listProjects()
        diagnostics = emptyList()
        benchInstances.clear()
        refreshProjectDiagram(project)
        val firstClass = project.targets().firstOrNull()?.name()
        selectedClassName = firstClass
        if (firstClass != null) {
            loadClassIntoEditor(project, firstClass)
        } else {
            openEditorClassName = null
            editorText = ""
            editorTargetLine = null
            statusMessage = "Empty project — tap New Class to begin"
        }
    }

    private fun refreshProjectDiagram(project: BlueJProject, compileSuccess: Boolean? = null) {
        val allEdges = mutableListOf<DependencyEdge>()
        val updatedCards = project.targets().map { target ->
            val sourcePath = project.rootDir().resolve("${target.name()}.java")
            val source = if (Files.isRegularFile(sourcePath)) {
                sourcePath.toFile().readText(StandardCharsets.UTF_8)
            } else {
                ""
            }
            val parsed = structureParser.parse(source)
            val metadata = parsed.firstOrNull { it.name() == target.name() } ?: parsed.firstOrNull()
            if (metadata != null) {
                allEdges.addAll(metadata.dependencies())
            }
            val fileErrors = diagnostics.count { diag ->
                diag.filePath().endsWith("${target.name()}.java")
            }
            val status = when {
                fileErrors > 0 -> CompileStatus.ERROR
                compileSuccess == true -> CompileStatus.COMPILED
                else -> cards.firstOrNull { it.model.name == target.name() }?.compileStatus
                    ?: CompileStatus.UNCOMPILED
            }
            ClassCardUiState(
                model = target,
                compileStatus = status,
                errorCount = fileErrors,
                metadata = metadata
            )
        }
        cards = updatedCards
        edges = allEdges
    }

    private fun loadClassIntoEditor(project: BlueJProject, className: String, targetLine: Int? = null) {
        val file = project.rootDir().resolve("$className.java")
        val content = if (Files.isRegularFile(file)) {
            file.toFile().readText(StandardCharsets.UTF_8)
        } else {
            ""
        }
        openEditorClassName = className
        editorText = content
        editorTargetLine = targetLine?.takeIf { it > 0 }
    }

    private fun jumpToEditorLine(fileName: String, lineNumber: Int): Boolean {
        val target = cards.firstOrNull { fileName.endsWith("${it.model.name}.java") }?.model?.name
            ?: return false
        if (openEditorClassName != target) {
            saveCurrentEditorFile()
            val project = projectRepository.openProject(activeProjectName)
            loadClassIntoEditor(project, target, lineNumber)
        } else {
            editorTargetLine = lineNumber.takeIf { it > 0 }
        }
        return true
    }

    private fun saveCurrentEditorFile() {
        val className = openEditorClassName ?: return
        val project = projectRepository.openProject(activeProjectName)
        val file = project.rootDir().resolve("$className.java")
        file.toFile().writeText(editorText, StandardCharsets.UTF_8)
        refreshProjectDiagram(project)
    }

    private fun createNewClass(className: String, targetType: String) {
        val project = projectRepository.openProject(activeProjectName)
        projectRepository.createClass(project.name(), className, targetType)
        val updated = projectRepository.openProject(project.name())
        projects = projectRepository.listProjects()
        selectedClassName = className
        loadClassIntoEditor(updated, className)
        refreshProjectDiagram(updated)
        statusMessage = "Created $className.java"
    }

    private fun deleteClass(className: String) {
        projectRepository.deleteClass(activeProjectName, className)
        val updated = projectRepository.openProject(activeProjectName)
        projects = projectRepository.listProjects()
        if (openEditorClassName == className) {
            val next = updated.targets().firstOrNull()?.name()
            if (next != null) loadClassIntoEditor(updated, next) else {
                openEditorClassName = null
                editorText = ""
                editorTargetLine = null
            }
        }
        if (selectedClassName == className) selectedClassName = updated.targets().firstOrNull()?.name()
        refreshProjectDiagram(updated)
        statusMessage = "Deleted $className"
    }

    private fun compileActiveProject() {
        saveCurrentEditorFile()
        val project = projectRepository.openProject(activeProjectName)
        val sourceFiles = project.targets()
            .map { project.rootDir().resolve("${it.name()}.java") }
            .filter { Files.isRegularFile(it) }
        if (sourceFiles.isEmpty()) {
            statusMessage = "Nothing to compile"
            return
        }

        isCompiling = true
        statusMessage = "Compiling with ECJ & D8..."
        backgroundExecutor.execute {
            val result = runCatching {
                val bootJar = ensureStdlibStubsJar()
                val outDir = File(cacheDir, "build/${project.name()}").toPath()
                Files.createDirectories(outDir)
                val compileResult = buildPipeline.compile(sourceFiles, outDir, bootJar, emptyList())
                if (compileResult.success()) {
                    val dexBytes = buildPipeline.toDex(compileResult.classFiles(), bootJar)
                    runnerClient.loadDex(dexBytes)
                }
                compileResult
            }
            runOnUiThread {
                isCompiling = false
                result.onSuccess { compileResult ->
                    if (compileResult.success()) {
                        benchInstances.clear()
                    }
                    diagnostics = compileResult.diagnostics()
                    refreshProjectDiagram(project, compileSuccess = compileResult.success())
                    statusMessage = if (compileResult.success()) {
                        "Compiled successfully"
                    } else {
                        "${compileResult.diagnostics().size} compile error(s)"
                    }
                }.onFailure { err ->
                    statusMessage = "Compile failed: ${err.message ?: err.javaClass.simpleName}"
                }
            }
        }
    }

    private fun ensureStdlibStubsJar(): Path {
        val target = File(cacheDir, "java-stdlib-stubs.jar")
        if (!target.exists()) {
            assets.open("java-stdlib-stubs.jar").use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return target.toPath()
    }

    private fun instantiateClass(
        className: String,
        instanceName: String,
        args: List<String>,
        onResult: (InvocationResult) -> Unit
    ) {
        statusMessage = "Instantiating $instanceName..."
        backgroundExecutor.execute {
            val res = runCatching {
                runnerClient.instantiate(className, instanceName, args)
            }.getOrElse { InvocationResult.failure(it.message ?: "Runner unavailable") }
            val events = runCatching { runnerClient.drainTerminalEvents() }.getOrDefault(emptyList())
            runOnUiThread {
                terminalEvents.addAll(events)
                if (res.success()) {
                    benchInstances.removeAll { it.name == instanceName }
                    benchInstances.add(ObjectInstanceUi(instanceName, className))
                    statusMessage = "Created $instanceName : $className"
                } else {
                    statusMessage = res.errorMessage() ?: "Instantiation failed"
                }
                onResult(res)
            }
        }
    }

    private fun invokeObjectMethod(
        instance: ObjectInstanceUi,
        method: MemberSignature,
        args: List<String>,
        onResult: (InvocationResult) -> Unit
    ) {
        statusMessage = "Running ${instance.name}.${method.name()}..."
        backgroundExecutor.execute {
            val res = runCatching {
                runnerClient.invokeMethod(instance.name, method.name(), args)
            }.getOrElse { InvocationResult.failure(it.message ?: "Runner unavailable") }
            val events = runCatching { runnerClient.drainTerminalEvents() }.getOrDefault(emptyList())
            runOnUiThread {
                terminalEvents.addAll(events)
                statusMessage = if (res.success()) "Ready" else (res.errorMessage() ?: "Runtime error")
                onResult(res)
            }
        }
    }

    private fun runClassMain(className: String, onResult: (InvocationResult) -> Unit) {
        statusMessage = "Running $className.main..."
        backgroundExecutor.execute {
            val res = runCatching {
                runnerClient.runMain(className, emptyList())
            }.getOrElse { InvocationResult.failure(it.message ?: "Runner unavailable") }
            val events = runCatching { runnerClient.drainTerminalEvents() }.getOrDefault(emptyList())
            runOnUiThread {
                terminalEvents.addAll(events)
                statusMessage = if (res.success()) "Finished $className.main" else (res.errorMessage() ?: "Runtime error")
                onResult(res)
            }
        }
    }

    private fun removeBenchInstance(instanceName: String) {
        benchInstances.removeAll { it.name == instanceName }
        backgroundExecutor.execute {
            runCatching { runnerClient.removeInstance(instanceName) }
        }
    }

    private fun resetVirtualMachine() {
        benchInstances.clear()
        statusMessage = "Virtual Machine reset"
        backgroundExecutor.execute {
            runCatching { runnerClient.resetVm() }
        }
    }

    private fun sendTerminalStdin(line: String) {
        terminalEvents.add(TerminalEvent.stdinEcho(line))
        backgroundExecutor.execute {
            runCatching { runnerClient.sendStdin(line) }
        }
    }

    private fun importProjectFromUri(uri: Uri) {
        val baseName = "ImportedProject"
        var candidate = baseName
        var idx = 1
        val existingNames = projects.map { it.name() }.toSet()
        while (existingNames.contains(candidate)) {
            candidate = "${baseName}_$idx"
            idx++
        }
        val targetDir = File(filesDir, "bluej_projects/$candidate").toPath()
        backgroundExecutor.execute {
            runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    zipCodec.importProject(stream, targetDir)
                }
            }.onSuccess {
                runOnUiThread {
                    projects = projectRepository.listProjects()
                    if (projects.any { it.name() == candidate }) {
                        openProjectByName(candidate)
                    }
                    statusMessage = "Imported $candidate"
                }
            }.onFailure { err ->
                runOnUiThread { statusMessage = "Import failed: ${err.message}" }
            }
        }
    }

    private fun exportProjectToUri(uri: Uri) {
        val project = projectRepository.openProject(activeProjectName)
        backgroundExecutor.execute {
            runCatching {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    zipCodec.exportProject(project.rootDir(), stream)
                }
            }.onSuccess {
                runOnUiThread { statusMessage = "Exported ${project.name()}.zip" }
            }.onFailure { err ->
                runOnUiThread { statusMessage = "Export failed: ${err.message}" }
            }
        }
    }

    @Composable
    private fun BlueJAppRoot() {
        var phonePane by remember { mutableStateOf(PrimaryPane.Diagram) }
        var tabletSecondaryPane by remember { mutableStateOf(SecondaryPane.Editor) }
        var benchExpandedOnPhone by remember { mutableStateOf(true) }

        var showNewClassDialog by remember { mutableStateOf(false) }
        var actionSheetCard by remember { mutableStateOf<ClassCardUiState?>(null) }
        var ctorDialogState by remember { mutableStateOf<Pair<ClassCardUiState, MemberSignature>?>(null) }
        var selectedBenchInstance by remember { mutableStateOf<ObjectInstanceUi?>(null) }
        var methodResultDialog by remember { mutableStateOf<Pair<String, InvocationResult>?>(null) }

        val runnerActions = RunnerUiActions(
            onNewClass = { showNewClassDialog = true },
            onCompile = { compileActiveProject() },
            onResetVm = { resetVirtualMachine() },
            onSelectClass = { card ->
                selectedClassName = card.model.name
                actionSheetCard = card
            },
            onClickBenchInstance = { instance -> selectedBenchInstance = instance }
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(BlueJColors.WindowBackground)
                .safeDrawingPadding()
        ) {
            val isTablet = maxWidth >= 600.dp

            if (isTablet) {
                TabletWorkspaceLayout(
                    secondaryPane = tabletSecondaryPane,
                    onSelectSecondaryPane = { tabletSecondaryPane = it },
                    actions = runnerActions,
                    onOpenProjects = { tabletSecondaryPane = SecondaryPane.Projects },
                    onJumpToEditorLine = { fileName, lineNumber ->
                        if (jumpToEditorLine(fileName, lineNumber)) {
                            tabletSecondaryPane = SecondaryPane.Editor
                        }
                    }
                )
            } else {
                PhoneWorkspaceLayout(
                    activePane = phonePane,
                    onSelectPane = { phonePane = it },
                    benchExpanded = benchExpandedOnPhone,
                    onToggleBench = { benchExpandedOnPhone = !benchExpandedOnPhone },
                    actions = runnerActions,
                    onJumpToEditorLine = { fileName, lineNumber ->
                        if (jumpToEditorLine(fileName, lineNumber)) {
                            phonePane = PrimaryPane.Editor
                        }
                    }
                )
            }

            if (showNewClassDialog) {
                NewClassDialog(
                    existingClassNames = cards.map { it.model.name }.toSet(),
                    onDismiss = { showNewClassDialog = false },
                    onCreate = { name, type ->
                        createNewClass(name, type)
                        showNewClassDialog = false
                    }
                )
            }

            actionSheetCard?.let { card ->
                ClassActionSheet(
                    card = card,
                    onDismiss = { actionSheetCard = null },
                    onInstantiate = { ctor ->
                        actionSheetCard = null
                        ctorDialogState = card to ctor
                    },
                    onRunMain = {
                        actionSheetCard = null
                        runClassMain(card.model.name) { res ->
                            if (!res.success()) {
                                methodResultDialog = "${card.model.name}.main" to res
                            }
                        }
                    },
                    onOpenEditor = {
                        val project = projectRepository.openProject(activeProjectName)
                        loadClassIntoEditor(project, card.model.name)
                        actionSheetCard = null
                        if (isTablet) tabletSecondaryPane = SecondaryPane.Editor
                        else phonePane = PrimaryPane.Editor
                    },
                    onCompile = {
                        actionSheetCard = null
                        compileActiveProject()
                    },
                    onDelete = {
                        actionSheetCard = null
                        deleteClass(card.model.name)
                    }
                )
            }

            ctorDialogState?.let { (card, ctor) ->
                val defaultName = card.model.name.replaceFirstChar { it.lowercase() } +
                    (benchInstances.size + 1)
                ConstructorParameterDialog(
                    className = card.model.name,
                    constructorSig = ctor,
                    defaultInstanceName = defaultName,
                    onDismiss = { ctorDialogState = null },
                    onConfirm = { instanceName, args ->
                        ctorDialogState = null
                        instantiateClass(card.model.name, instanceName, args) { res ->
                            if (!res.success()) {
                                methodResultDialog = "new ${card.model.name}" to res
                            }
                        }
                    }
                )
            }

            selectedBenchInstance?.let { instance ->
                val card = cards.firstOrNull { it.model.name == instance.className }
                val methods = card?.metadata?.methods().orEmpty()
                ObjectMethodSheet(
                    instance = instance,
                    methods = methods,
                    onDismiss = { selectedBenchInstance = null },
                    onInvokeMethod = { method, args ->
                        selectedBenchInstance = null
                        invokeObjectMethod(instance, method, args) { res ->
                            if (!res.success() || (res.returnType() != null && res.returnType() != "void")) {
                                methodResultDialog = "${instance.name}.${method.name()}" to res
                            }
                        }
                    },
                    onRemove = {
                        selectedBenchInstance = null
                        removeBenchInstance(instance.name)
                    }
                )
            }

            methodResultDialog?.let { (title, res) ->
                MethodResultDialog(
                    title = title,
                    result = res,
                    onDismiss = { methodResultDialog = null }
                )
            }
        }
    }

    @Composable
    private fun PhoneWorkspaceLayout(
        activePane: PrimaryPane,
        onSelectPane: (PrimaryPane) -> Unit,
        benchExpanded: Boolean,
        onToggleBench: () -> Unit,
        actions: RunnerUiActions,
        onJumpToEditorLine: (String, Int) -> Unit
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlueJColors.WindowBackground)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BlueJChromeButton(
                        label = activeProjectName,
                        contentDesc = "Project Menu",
                        onClick = { onSelectPane(PrimaryPane.Projects) },
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    BlueJChromeButton(
                        label = "+ Class",
                        contentDesc = "Create New Class",
                        onClick = actions.onNewClass
                    )
                    BlueJChromeButton(
                        label = "Compile",
                        contentDesc = "Compile Project",
                        onClick = actions.onCompile
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VmActivityIndicator(active = isCompiling, modifier = Modifier.width(32.dp))
                    BlueJChromeButton(
                        label = "↻",
                        contentDesc = "Reset Virtual Machine",
                        onClick = actions.onResetVm
                    )
                }
            }

            // Active Pane
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
            ) {
                when (activePane) {
                    PrimaryPane.Diagram -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ClassDiagramScreen(
                                cards = cards,
                                edges = edges,
                                selectedClassName = selectedClassName,
                                onSelectClass = actions.onSelectClass,
                                onCreateFirstClass = actions.onNewClass,
                                modifier = Modifier.weight(1f)
                            )
                            ObjectBenchTray(
                                instances = benchInstances,
                                collapsible = true,
                                expanded = benchExpanded,
                                onToggleExpand = onToggleBench,
                                onClickInstance = actions.onClickBenchInstance
                            )
                        }
                    }
                    PrimaryPane.Editor -> EditorPane(showQuickSymbolBar = true)
                    PrimaryPane.Terminal -> TerminalPane(onJumpToEditorLine = onJumpToEditorLine)
                    PrimaryPane.Projects -> ProjectsPane()
                }
            }

            // Compact Status Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlueJColors.StatusBarBg)
                    .border(BorderStroke(1.dp, Color(0xFFB5B5B5)))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusMessage,
                    fontSize = 12.sp,
                    color = Color(0xFF222222),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${cards.size} classes • ${benchInstances.size} objects",
                    fontSize = 11.sp,
                    color = Color(0xFF444444)
                )
            }

            // Persistent 4-tab Bottom Navigation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlueJColors.WindowBackground)
                    .border(BorderStroke(1.dp, Color(0xFFC8C8C8)))
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                PrimaryPane.entries.forEach { pane ->
                    val selected = pane == activePane
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .background(
                                if (selected) BlueJColors.ClassCard else Color.Transparent,
                                RoundedCornerShape(4.dp)
                            )
                            .then(
                                if (selected) Modifier.border(1.dp, Color.Black, RoundedCornerShape(4.dp))
                                else Modifier
                            )
                            .clickable(role = Role.Tab) { onSelectPane(pane) }
                            .semantics { contentDescription = "${pane.name} tab" },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = pane.name,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = Color.Black
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun TabletWorkspaceLayout(
        secondaryPane: SecondaryPane,
        onSelectSecondaryPane: (SecondaryPane) -> Unit,
        actions: RunnerUiActions,
        onOpenProjects: () -> Unit,
        onJumpToEditorLine: (String, Int) -> Unit
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar with project title & VM activity bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlueJColors.WindowBackground)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "BlueJ: $activeProjectName",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier.clickable { onOpenProjects() }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VmActivityIndicator(active = isCompiling, modifier = Modifier.width(80.dp))
                    BlueJChromeButton(
                        label = "Reset VM",
                        contentDesc = "Reset Virtual Machine",
                        onClick = actions.onResetVm
                    )
                }
            }

            // Main workspace row: Left Tool Rail + Central Diagram + Right Split Pane
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Left Tool Rail
                Column(
                    modifier = Modifier
                        .width(132.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BlueJChromeButton(
                        label = "New Class...",
                        contentDesc = "Create New Class",
                        onClick = actions.onNewClass,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BlueJChromeButton(
                        label = "Compile",
                        contentDesc = "Compile Project",
                        onClick = actions.onCompile,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Views",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF444444)
                    )
                    SecondaryPane.entries.forEach { pane ->
                        val selected = pane == secondaryPane
                        OutlinedButton(
                            onClick = { onSelectSecondaryPane(pane) },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) BlueJColors.ClassCard else Color(0xFFF4F4F4),
                                contentColor = Color.Black
                            ),
                            border = BorderStroke(if (selected) 2.dp else 1.dp, BlueJColors.PaneBorder),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = pane.name,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                // Center: Class Diagram + Persistent Bottom Object Bench
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ClassDiagramScreen(
                        cards = cards,
                        edges = edges,
                        selectedClassName = selectedClassName,
                        onSelectClass = actions.onSelectClass,
                        onCreateFirstClass = actions.onNewClass,
                        modifier = Modifier.weight(1f)
                    )
                    ObjectBenchTray(
                        instances = benchInstances,
                        collapsible = false,
                        expanded = true,
                        onToggleExpand = {},
                        onClickInstance = actions.onClickBenchInstance
                    )
                }

                // Right Split Pane: Editor / Terminal / Projects
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    when (secondaryPane) {
                        SecondaryPane.Editor -> EditorPane(showQuickSymbolBar = false)
                        SecondaryPane.Terminal -> TerminalPane(onJumpToEditorLine = onJumpToEditorLine)
                        SecondaryPane.Projects -> ProjectsPane()
                    }
                }
            }

            // Bottom Status Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlueJColors.StatusBarBg)
                    .border(BorderStroke(1.dp, Color(0xFFB5B5B5)))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = statusMessage,
                    fontSize = 12.sp,
                    color = Color(0xFF222222),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${cards.size} classes • ${benchInstances.size} objects",
                    fontSize = 11.sp,
                    color = Color(0xFF444444)
                )
            }
        }
    }

    @Composable
    private fun EditorPane(showQuickSymbolBar: Boolean) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = BlueJColors.EditorBackground,
            shape = RoundedCornerShape(5.dp),
            border = BorderStroke(1.dp, BlueJColors.PaneBorder)
        ) {
            JavaEditorScreen(
                activeFileName = openEditorClassName?.let { "$it.java" },
                content = editorText,
                diagnostics = diagnostics,
                onContentChange = { editorText = it },
                onRecompileClick = { compileActiveProject() },
                openFiles = cards.map { "${it.model.name}.java" },
                onSelectFile = { fileName ->
                    saveCurrentEditorFile()
                    val project = projectRepository.openProject(activeProjectName)
                    loadClassIntoEditor(project, fileName.removeSuffix(".java"))
                },
                editorTargetLine = editorTargetLine,
                showSymbolBar = showQuickSymbolBar
            )
        }
    }

    @Composable
    private fun TerminalPane(onJumpToEditorLine: (String, Int) -> Unit) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = BlueJColors.TerminalSurface,
            shape = RoundedCornerShape(5.dp),
            border = BorderStroke(1.dp, BlueJColors.PaneBorder)
        ) {
            TerminalScreen(
                events = terminalEvents,
                onClearClick = { terminalEvents.clear() },
                onStopClick = { resetVirtualMachine() },
                onSendStdin = { line -> sendTerminalStdin(line) },
                onStackFrameClick = { frame ->
                    onJumpToEditorLine(frame.fileName(), frame.lineNumber())
                }
            )
        }
    }

    @Composable
    private fun ProjectsPane() {
        ProjectsScreen(
            projects = projects,
            activeProjectName = activeProjectName,
            onSelectProject = { openProjectByName(it) },
            onCreateProject = { name ->
                projectRepository.createProject(name)
                projects = projectRepository.listProjects()
                openProjectByName(name)
            },
            onImportZip = { importZipLauncher.launch(arrayOf("application/zip", "*/*")) },
            onExportZip = { exportZipLauncher.launch("$activeProjectName.zip") }
        )
    }
}

private data class RunnerUiActions(
    val onNewClass: () -> Unit,
    val onCompile: () -> Unit,
    val onResetVm: () -> Unit,
    val onSelectClass: (ClassCardUiState) -> Unit,
    val onClickBenchInstance: (ObjectInstanceUi) -> Unit
)

@Composable
private fun BlueJChromeButton(
    label: String,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color(0xFFF4F4F4),
            contentColor = Color(0xFF111111)
        ),
        border = BorderStroke(1.dp, Color(0xFF8E8E8E)),
        shape = RoundedCornerShape(4.dp),
        modifier = modifier
            .defaultMinSize(minWidth = 36.dp, minHeight = 48.dp)
            .semantics { contentDescription = contentDesc }
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VmActivityIndicator(active: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(14.dp)
            .background(Color.White, RoundedCornerShape(2.dp))
            .border(1.dp, BlueJColors.VmBorder, RoundedCornerShape(2.dp))
            .semantics { contentDescription = if (active) "VM busy" else "VM idle" }
    ) {
        if (active) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.5f)
                    .background(BlueJColors.VmNavy)
            )
        }
    }
}
