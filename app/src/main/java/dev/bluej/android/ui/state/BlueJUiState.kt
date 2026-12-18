package dev.bluej.android.ui.state

import dev.bluej.android.compiler.CompileDiagnostic
import dev.bluej.android.parser.DependencyEdge
import dev.bluej.android.parser.MemberSignature
import dev.bluej.android.runner.InvocationResult
import dev.bluej.android.runner.TerminalEvent

/**
 * Top-level lifecycle state of the active BlueJ project workspace.
 */
enum class ProjectStatus {
    Empty,
    Normal,
    Compiling,
    CompileError,
    RuntimeError
}

/**
 * UI representation of a single class/interface/unit-test card on the Class Diagram.
 */
data class DiagramCardUiState(
    val name: String,
    val type: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val compiled: Boolean,
    val errorCount: Int = 0,
    val hasMainMethod: Boolean = false,
    val constructors: List<MemberSignature> = emptyList(),
    val methods: List<MemberSignature> = emptyList(),
    val dependencies: List<DependencyEdge> = emptyList()
)

/**
 * UI representation of a live instance on the Object Bench.
 */
data class ObjectBenchPill(
    val instanceName: String,
    val className: String
)

/**
 * Immutable UI state exposed by [BlueJViewModel].
 */
data class BlueJUiState(
    val status: ProjectStatus = ProjectStatus.Empty,
    val projectName: String? = null,
    val availableProjects: List<String> = emptyList(),
    val cards: List<DiagramCardUiState> = emptyList(),
    val diagnostics: List<CompileDiagnostic> = emptyList(),
    val objectBench: List<ObjectBenchPill> = emptyList(),
    val terminalEvents: List<TerminalEvent> = emptyList(),
    val activeFileName: String? = null,
    val editorContent: String = "",
    val editorTargetLine: Int? = null,
    val validationError: String? = null,
    val lastInvocationResult: InvocationResult? = null,
    val statusMessage: String = ""
)
