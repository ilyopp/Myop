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
import androidx.compose.material3.Button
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
