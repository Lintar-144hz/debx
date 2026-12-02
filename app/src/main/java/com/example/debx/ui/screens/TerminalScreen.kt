package com.example.debx.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.debx.core.model.TerminalLineType
import com.example.debx.core.model.TerminalSession
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDebxColors

@Composable
fun TerminalScreen(
    sessions: List<TerminalSession>,
    activeSessionId: String,
    commandHistory: List<String>,
    fontSizeSp: Int,
    onSelectSession: (String) -> Unit,
    onNewSession: () -> Unit,
    onCloseSession: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    onStopProcess: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDebxColors.current
    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    var commandInput by rememberSaveable { mutableStateOf("") }
    var historyCursor by rememberSaveable { mutableIntStateOf(-1) }
    val listState = rememberLazyListState()

    val lineCount = activeSession?.lines?.size ?: 0
    LaunchedEffect(lineCount, activeSessionId) {
        if (lineCount > 0) {
            listState.animateScrollToItem(lineCount - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ext.terminalSurface)
            .imePadding()
    ) {
        // Multi-session tty tab bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sessions.forEach { session ->
                    val selected = session.id == activeSession?.id
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSession(session.id) },
                        modifier = Modifier.testTag("terminal_tab_${session.title}"),
                        label = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (session.isRunningProcess) "${session.title} •" else session.title,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                if (sessions.size > 1) {
                                    IconButton(
                                        onClick = { onCloseSession(session.id) },
                                        modifier = Modifier.size(18.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(R.string.cd_close_session),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                IconButton(
                    onClick = onNewSession,
                    modifier = Modifier.testTag("terminal_new_tab_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.cd_new_session),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Working directory status line
        if (activeSession != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${activeSession.environmentTag}  ${activeSession.workingDirectory}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (activeSession.isRunningProcess) {
                    IconButton(
                        onClick = { onStopProcess(activeSession.id) },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("terminal_stop_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = stringResource(R.string.cd_stop_process),
                            tint = ext.statusDenied,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Terminal Scrollback Output
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val lines = activeSession?.lines ?: emptyList()
            items(lines, key = { it.id }) { line ->
                val color = when (line.type) {
                    TerminalLineType.COMMAND -> MaterialTheme.colorScheme.primary
                    TerminalLineType.STDOUT -> MaterialTheme.colorScheme.onSurface
                    TerminalLineType.STDERR -> ext.statusDenied
                    TerminalLineType.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant
                    TerminalLineType.WARNING -> ext.statusPending
                    TerminalLineType.XENUS_DENIED -> ext.statusDenied
                }
                val prefix = if (line.type == TerminalLineType.COMMAND) "$ " else ""
                Text(
                    text = "$prefix${line.text}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 5).sp,
                        fontWeight = if (line.type == TerminalLineType.COMMAND) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = color
                )
            }
        }

        // Quick developer key & command bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickTermKey("↑") {
                if (commandHistory.isNotEmpty()) {
                    val next = if (historyCursor == -1) commandHistory.lastIndex else (historyCursor - 1).coerceAtLeast(0)
                    historyCursor = next
                    commandInput = commandHistory[next]
                }
            }
            QuickTermKey("↓") {
                if (commandHistory.isNotEmpty() && historyCursor != -1) {
                    if (historyCursor >= commandHistory.lastIndex) {
                        historyCursor = -1
                        commandInput = ""
                    } else {
                        historyCursor += 1
                        commandInput = commandHistory[historyCursor]
                    }
                }
            }
            QuickTermKey("/") { commandInput += "/" }
            QuickTermKey("-") { commandInput += "-" }
            QuickTermKey("|") { commandInput += " | " }
            QuickTermKey("help") { onRunCommand("help") }
            QuickTermKey("debx status") { onRunCommand("debx status") }
            QuickTermKey("uname -a") { onRunCommand("uname -a") }
            QuickTermKey("pkg update") { onRunCommand("pkg update") }
            QuickTermKey("./xenus") { onRunCommand("./xenus") }
            QuickTermKey("clear") { onRunCommand("clear") }
        }

        // Command Input Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 8.dp)
            )
            OutlinedTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_command_input"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.terminal_placeholder),
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = fontSizeSp.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val toRun = commandInput
                        commandInput = ""
                        historyCursor = -1
                        onRunCommand(toRun)
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
            Spacer(Modifier.width(6.dp))
            IconButton(
                onClick = {
                    val toRun = commandInput
                    commandInput = ""
                    historyCursor = -1
                    onRunCommand(toRun)
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("terminal_send_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.cd_send_command),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun QuickTermKey(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
