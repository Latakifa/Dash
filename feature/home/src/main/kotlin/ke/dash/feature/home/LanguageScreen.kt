package ke.dash.feature.home

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ke.dash.core.data.settings.AppLanguage

/** Account › Language: follow the phone, English or Kiswahili. Switches straight away. */
@Composable
internal fun LanguageRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var selected by remember { mutableStateOf(AppLanguage.current(context)) }
    LanguageScreen(
        selected = selected,
        onSelect = { tag ->
            if (tag != selected) {
                selected = tag
                activity?.let { AppLanguage.set(it, tag) }
            }
        },
        onBack = onBack,
    )
}

@Composable
internal fun LanguageScreen(selected: String?, onSelect: (String?) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.home_back))
            }
            Text(stringResource(R.string.account_language), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        }
        Column(Modifier.padding(horizontal = 20.dp).selectableGroup()) {
            LanguageOption(stringResource(R.string.language_system), stringResource(R.string.language_system_body), selected == null) { onSelect(null) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            // Each language is named in itself, so people can find theirs whatever the app is showing.
            LanguageOption("English", "English", selected == "en") { onSelect("en") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LanguageOption("Kiswahili", "Swahili", selected == "sw") { onSelect("sw") }
            Spacer(Modifier.heightIn(min = 16.dp))
            Text(
                stringResource(R.string.language_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun LanguageOption(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        RadioButton(selected = selected, onClick = null)
    }
}
