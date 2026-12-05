package com.myop.app.ui

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myop.app.Updater
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.myop.app.Language
import com.myop.app.R

@Composable
fun SettingsScreen() {
    val activity = LocalContext.current as Activity
    val current = remember { Language.current(activity) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
    ) {
        Text(
            stringResource(R.string.tab_settings),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            stringResource(R.string.language),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
        )
        Column(Modifier.selectableGroup()) {
            for ((tag, name) in Language.choices) {
                ListItem(
                    modifier = Modifier.selectable(
                        selected = tag == current,
                        role = Role.RadioButton,
                        onClick = { if (tag != current) Language.set(activity, tag) },
                    ),
                    leadingContent = { RadioButton(selected = tag == current, onClick = null) },
                    headlineContent = { Text(name) },
                )
            }
        }
        UpdatesSection()
    }
}

@Composable
private fun UpdatesSection() {
    val context = LocalContext.current.applicationContext
    val state by Updater.state.collectAsStateWithLifecycle()
    var auto by remember { mutableStateOf(Updater.auto(context) == true) }
    val busy = state is Updater.State.Checking || state is Updater.State.Downloading
    Text(
        stringResource(R.string.updates),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
    )
    ListItem(
        modifier = Modifier.toggleable(value = auto, role = Role.Switch) {
            auto = it
            Updater.setAuto(context, it)
        },
        headlineContent = { Text(stringResource(R.string.auto_updates)) },
        supportingContent = { Text(stringResource(R.string.auto_updates_text)) },
        trailingContent = { Switch(checked = auto, onCheckedChange = null) },
    )
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.version, Updater.current(context)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val status = when (val s = state) {
            Updater.State.Idle -> null
            Updater.State.Checking -> stringResource(R.string.update_checking)
            Updater.State.UpToDate -> stringResource(R.string.update_none)
            is Updater.State.Available -> stringResource(R.string.update_available, s.version)
            is Updater.State.Downloading -> stringResource(R.string.update_downloading, s.percent)
            Updater.State.Installing -> stringResource(R.string.update_installing)
            is Updater.State.Failed -> stringResource(s.res)
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        (state as? Updater.State.Downloading)?.let {
            LinearProgressIndicator(progress = { it.percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
        if (state is Updater.State.Available) {
            Button(onClick = { Updater.startInstall(context) }) { Text(stringResource(R.string.update_install)) }
        } else {
            OutlinedButton(enabled = !busy, onClick = { Updater.startCheck(context, install = false) }) {
                Text(stringResource(R.string.check_updates))
            }
        }
    }
}

@Composable
fun UpdatesChoiceScreen(onChosen: () -> Unit) {
    val context = LocalContext.current.applicationContext
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.auto_updates), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.updates_question),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = {
                    Updater.setAuto(context, true)
                    onChosen()
                },
                modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp),
            ) { Text(stringResource(R.string.enable)) }
            OutlinedButton(
                onClick = {
                    Updater.setAuto(context, false)
                    onChosen()
                },
                modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp),
            ) { Text(stringResource(R.string.not_now)) }
            Text(
                stringResource(R.string.updates_settings_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun LanguageScreen(onChosen: () -> Unit) {
    val activity = LocalContext.current as Activity
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Myop", style = MaterialTheme.typography.displaySmall)
            Text(
                "Choisissez votre langue\nChoose your language",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            for ((tag, name) in Language.choices) {
                Button(
                    onClick = {
                        Language.set(activity, tag)
                        onChosen()
                    },
                    modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp),
                ) { Text(name) }
            }
        }
    }
}
