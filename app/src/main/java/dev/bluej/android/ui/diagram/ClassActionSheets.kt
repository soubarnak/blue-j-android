package dev.bluej.android.ui.diagram

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bluej.android.parser.MemberSignature
import dev.bluej.android.project.ProjectRepository
import dev.bluej.android.runner.InvocationResult

@Composable
fun NewClassDialog(
    existingClassNames: Set<String>,
    onDismiss: () -> Unit,
    onCreate: (className: String, targetType: String) -> Unit
) {
    var className by remember { mutableStateOf("") }
    var targetType by remember { mutableStateOf("ClassTarget") }

    val validationError = when {
        className.isBlank() -> null
        !ProjectRepository.isValidJavaIdentifier(className) -> "Invalid Java identifier"
        existingClassNames.contains(className) -> "Class '$className' already exists"
        else -> null
    }
    val canCreate = className.isNotBlank() && validationError == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New Class", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = className,
                    onValueChange = { className = it.trim() },
                    label = { Text("Class Name") },
                    singleLine = true,
                    isError = validationError != null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (validationError != null) {
                    Text(
                        text = validationError,
                        color = BlueJColors.StopDarkRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text("Class Type", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "ClassTarget" to "Class",
                        "InterfaceTarget" to "Interface",
                        "UnitTestTarget" to "Unit Test"
                    ).forEach { (typeKey, label) ->
                        val selected = targetType == typeKey
                        OutlinedButton(
                            onClick = { targetType = typeKey },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) BlueJColors.ClassCard else Color.Transparent,
                                contentColor = Color.Black
                            ),
                            border = BorderStroke(if (selected) 2.dp else 1.dp, Color.Black),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(label, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(className, targetType) },
                enabled = canCreate,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ClassActionSheet(
    card: ClassCardUiState,
    onDismiss: () -> Unit,
    onInstantiate: (MemberSignature) -> Unit,
    onRunMain: () -> Unit,
    onOpenEditor: () -> Unit,
    onCompile: () -> Unit,
    onDelete: () -> Unit
) {
    val constructors = card.metadata?.constructors()?.takeIf { it.isNotEmpty() }
        ?: listOf(MemberSignature(card.model.name, "", emptyList(), false))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = card.model.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (card.compileStatus == CompileStatus.COMPILED &&
                    card.model.type != "InterfaceTarget"
                ) {
                    for (ctor in constructors) {
                        val sig = "new ${card.model.name}(${ctor.parameterTypes().joinToString(", ")})"
                        Button(
                            onClick = { onInstantiate(ctor) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BlueJColors.ClassCard,
                                contentColor = Color.Black
                            ),
                            border = BorderStroke(1.dp, Color.Black),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(sig, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }
                    }
                    if (card.metadata?.hasMainMethod() == true) {
                        Button(
                            onClick = onRunMain,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BlueJColors.UnitTestCard,
                                contentColor = Color.Black
                            ),
                            border = BorderStroke(1.dp, Color.Black),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                "void main(String[] args)",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else if (card.compileStatus != CompileStatus.COMPILED) {
                    Text(
                        text = "Compile first to create objects or run main().",
                        fontSize = 12.sp,
                        color = Color(0xFF555555)
                    )
                }
                OutlinedButton(
                    onClick = onOpenEditor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Open Editor")
                }
                OutlinedButton(
                    onClick = onCompile,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Compile")
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Delete Class", color = BlueJColors.StopDarkRed)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
fun ConstructorParameterDialog(
    className: String,
    constructorSig: MemberSignature,
    defaultInstanceName: String,
    onDismiss: () -> Unit,
    onConfirm: (instanceName: String, args: List<String>) -> Unit
) {
    var instanceName by remember { mutableStateOf(defaultInstanceName) }
    val paramValues = remember(constructorSig) {
        mutableStateListOf<String>().apply {
            repeat(constructorSig.parameterTypes().size) { add("") }
        }
    }

    val instanceError = if (!ProjectRepository.isValidJavaIdentifier(instanceName)) {
        "Invalid Java instance identifier"
    } else {
        null
    }
    val paramErrors = constructorSig.parameterTypes().mapIndexed { idx, typeName ->
        validateParameterValue(typeName, paramValues.getOrElse(idx) { "" })
    }
    val hasErrors = instanceError != null || paramErrors.any { it != null }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "new $className(${constructorSig.parameterTypes().joinToString(", ")})",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = instanceName,
                    onValueChange = { instanceName = it.trim() },
                    label = { Text("Instance name on Object Bench") },
                    singleLine = true,
                    isError = instanceError != null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (instanceError != null) {
                    Text(instanceError, color = BlueJColors.StopDarkRed, fontSize = 12.sp)
                }
                constructorSig.parameterTypes().forEachIndexed { idx, typeName ->
                    OutlinedTextField(
                        value = paramValues[idx],
                        onValueChange = { paramValues[idx] = it },
                        label = { Text("arg$idx ($typeName)") },
                        singleLine = true,
                        isError = paramErrors[idx] != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    paramErrors[idx]?.let { err ->
                        Text(err, color = BlueJColors.StopDarkRed, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(instanceName, paramValues.toList()) },
                enabled = !hasErrors,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Ok")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ObjectMethodSheet(
    instance: ObjectInstanceUi,
    methods: List<MemberSignature>,
    onDismiss: () -> Unit,
    onInvokeMethod: (MemberSignature, List<String>) -> Unit,
    onRemove: () -> Unit
) {
    var selectedMethod by remember { mutableStateOf<MemberSignature?>(null) }
    val argValues = remember(selectedMethod) {
        mutableStateListOf<String>().apply {
            repeat(selectedMethod?.parameterTypes()?.size ?: 0) { add("") }
        }
    }

    val activeMethod = selectedMethod
    if (activeMethod != null && activeMethod.parameterTypes().isNotEmpty()) {
        val errors = activeMethod.parameterTypes().mapIndexed { idx, typeName ->
            validateParameterValue(typeName, argValues.getOrElse(idx) { "" })
        }
        AlertDialog(
            onDismissRequest = { selectedMethod = null },
            title = {
                Text(
                    text = "${instance.name}.${activeMethod.name()}(...)",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    activeMethod.parameterTypes().forEachIndexed { idx, typeName ->
                        OutlinedTextField(
                            value = argValues[idx],
                            onValueChange = { argValues[idx] = it },
                            label = { Text("arg$idx ($typeName)") },
                            singleLine = true,
                            isError = errors[idx] != null,
                            modifier = Modifier.fillMaxWidth()
                        )
                        errors[idx]?.let { err ->
                            Text(err, color = BlueJColors.StopDarkRed, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onInvokeMethod(activeMethod, argValues.toList()) },
                    enabled = errors.all { it == null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Call")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { selectedMethod = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Back")
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${instance.name} : ${instance.className}",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (methods.isEmpty()) {
                    Text("No public methods found.", fontSize = 12.sp, color = Color(0xFF555555))
                } else {
                    for (method in methods) {
                        val signature = "${method.returnType()} ${method.name()}(${method.parameterTypes().joinToString(", ")})"
                        OutlinedButton(
                            onClick = {
                                if (method.parameterTypes().isEmpty()) {
                                    onInvokeMethod(method, emptyList())
                                } else {
                                    selectedMethod = method
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(signature, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }
                    }
                }
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Remove from Object Bench", color = BlueJColors.StopDarkRed)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
fun MethodResultDialog(
    title: String,
    result: InvocationResult,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (result.success()) {
                    Text(
                        text = "Returned (${result.returnType() ?: "void"}):",
                        fontSize = 12.sp,
                        color = Color(0xFF555555)
                    )
                    Text(
                        text = result.formattedValue().orEmpty().ifEmpty { "(void)" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text = result.errorMessage() ?: "Execution failed",
                        color = BlueJColors.StopDarkRed,
                        fontSize = 13.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Ok")
            }
        }
    )
}

private fun validateParameterValue(typeName: String, rawValue: String): String? {
    val trimmed = rawValue.trim()
    return when (typeName) {
        "int", "Integer" -> if (trimmed.toIntOrNull() == null) "Enter a valid int" else null
        "long", "Long" -> if (trimmed.toLongOrNull() == null) "Enter a valid long" else null
        "double", "Double", "float", "Float" -> if (trimmed.toDoubleOrNull() == null) "Enter a valid number" else null
        "boolean", "Boolean" -> if (trimmed != "true" && trimmed != "false") "Enter true or false" else null
        else -> null
    }
}
