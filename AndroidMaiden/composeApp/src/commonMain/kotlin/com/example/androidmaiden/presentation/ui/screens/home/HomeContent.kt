package com.example.androidmaiden.presentation.ui.screens.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.features.character.*
import com.example.androidmaiden.presentation.ui.features.panel.PanelOfTask
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun HomeContent(
    isExpanded: Boolean,
    isMedium: Boolean,
    showCharacterDialog: Boolean,
    onShowCharacterDialogChange: (Boolean) -> Unit,
    characterLayout: CharacterLayout,
    onCharacterLayoutChange: (CharacterLayout) -> Unit,
    dialogText: String,
    tasks: @Composable () -> Unit = { PanelOfTask(koinViewModel()) }
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val height = (maxHeight * 0.32f).coerceIn(144.dp, if (isExpanded) 320.dp else 240.dp)
        val companion = @Composable {
            CompanionCard(height, showCharacterDialog, onShowCharacterDialogChange,
                characterLayout, onCharacterLayoutChange, dialogText)
        }
        if (isExpanded) {
            Row(Modifier.widthIn(max = 1280.dp).fillMaxSize().padding(AppSpacing.large),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.section)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { companion() }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { tasks() }
            }
        } else {
            Column(Modifier.widthIn(max = if (isMedium) 600.dp else maxWidth).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(AppSpacing.large),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                companion()
                tasks()
            }
        }
    }
}

@Composable
private fun CompanionCard(
    height: Dp,
    showCharacterDialog: Boolean,
    onShowCharacterDialogChange: (Boolean) -> Unit,
    characterLayout: CharacterLayout,
    onCharacterLayoutChange: (CharacterLayout) -> Unit,
    dialogText: String
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(AppSpacing.large)) {
            val canFit = maxWidth >= height * 0.8f + AppSpacing.large + 168.dp * LocalDensity.current.fontScale
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val horizontal = characterLayout == CharacterLayout.Horizontal
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource("home_companion"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconToggleButton(checked = showCharacterDialog, onCheckedChange = onShowCharacterDialogChange) {
                        Icon(if (showCharacterDialog) Icons.Default.ChatBubble else Icons.Default.ChatBubbleOutline,
                            stringResource(if (showCharacterDialog) "home_hide" else "home_show"))
                    }
                    if (canFit) {
                        IconButton(enabled = showCharacterDialog, onClick = {
                            onCharacterLayoutChange(if (horizontal) CharacterLayout.Vertical else CharacterLayout.Horizontal)
                        }) {
                            Icon(if (horizontal) Icons.Default.ViewAgenda else Icons.Default.ViewWeek,
                                stringResource(if (horizontal) "home_stack" else "home_side"))
                        }
                    }
                }
                val portrait = @Composable {
                    AnimatedFloating { offset ->
                        CharacterIllustration(Modifier.height(height).aspectRatio(0.8f).then(offset))
                    }
                }
                if (showCharacterDialog && horizontal && canFit) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                        portrait()
                        CharacterDialog(dialogText, Modifier.weight(1f))
                    }
                } else {
                    portrait()
                    if (showCharacterDialog) {
                        Spacer(Modifier.height(AppSpacing.large))
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                            Text(dialogText, Modifier.padding(AppSpacing.large), textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}
