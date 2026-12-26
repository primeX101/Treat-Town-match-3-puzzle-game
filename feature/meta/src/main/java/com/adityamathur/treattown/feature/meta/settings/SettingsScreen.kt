package com.adityamathur.treattown.feature.meta.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.adityamathur.treattown.core.data.Ads
import com.adityamathur.treattown.core.data.EventTheme
import com.adityamathur.treattown.core.data.ScreenRotation
import com.adityamathur.treattown.core.data.Store
import com.adityamathur.treattown.core.data.GameSettings
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.feature.meta.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data object SettingsRoute

/** Public links the app provides (from gradle.properties). */
data class SettingsLinks(
    val privacyPolicyUrl: String,
    val supportEmail: String,
    val versionName: String,
)

fun NavGraphBuilder.settingsScreen(onBack: () -> Unit, links: SettingsLinks, debugTools: Boolean = false) {
    composable<SettingsRoute> { SettingsScreen(onBack, links, debugTools) }
}

/** The shipped languages, as BCP 47 tags; empty means "follow the phone". */
object AppLanguages {
    val tags = listOf("en", "es", "pt-BR", "hi", "id", "ru", "de", "fr", "tr")

    fun current(): String = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore(',')

    /** Applies at once (the activity is recreated) and is remembered by the system. */
    fun set(tag: String) {
        AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag))
    }

    /** Matches "in"/"id" and "pt-BR" variants back to a listed tag. */
    fun normalize(tag: String): String = when {
        tag.isEmpty() -> ""
        tag.startsWith("in") || tag.startsWith("id") -> "id"
        tag.startsWith("pt") -> "pt-BR"
        else -> tags.firstOrNull { tag.startsWith(it) } ?: ""
    }
}

data class SettingsUiState(
    val settings: GameSettings = GameSettings(),
    val notifications: Boolean = true,
    val debugEvent: EventTheme? = null,
    /** UMP says this player must be able to change their ad consent. */
    val privacyOptions: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val player: PlayerRepository,
    private val ads: Ads,
    private val store: Store,
) : ViewModel() {
    val state: StateFlow<SettingsUiState> = combine(player.progress, ads.privacyOptionsRequired) { p, privacy ->
        SettingsUiState(p.settings, p.notificationsEnabled, p.debugEvent, privacy)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun update(change: (GameSettings) -> GameSettings) {
        viewModelScope.launch { player.updateSettings(change) }
    }

    fun setNotifications(on: Boolean) {
        viewModelScope.launch {
            player.setNotificationsEnabled(on)
            if (on) player.markNotificationPromptShown()
        }
    }

    fun privacyOptions() = ads.showPrivacyOptions()

    fun restorePurchases() = store.restore()

    fun setDebugEvent(theme: EventTheme?) {
        viewModelScope.launch { player.setDebugEvent(theme) }
    }
}

private val Cocoa = Color(0xFF4A2E22)
private val Strawberry = Color(0xFFE85D8F)
private val Cream = Color(0xFFFFF6EC)

@Composable
fun SettingsScreen(onBack: () -> Unit, links: SettingsLinks, debugTools: Boolean, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var languageDialog by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.setNotifications(granted)
    }
    val s = state.settings

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val back = stringResource(R.string.settings_back)
            TextButton(onClick = onBack, modifier = Modifier.size(48.dp).semantics { contentDescription = back }) {
                Text("‹", fontSize = 30.sp, color = Cocoa)
            }
            Text(
                stringResource(R.string.feature_settings),
                color = Cocoa, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.semantics { heading() },
            )
        }

        Section(stringResource(R.string.settings_section_sound)) {
            SwitchRow(stringResource(R.string.settings_sound), null, s.sound) { on -> viewModel.update { it.copy(sound = on) } }
            SwitchRow(stringResource(R.string.settings_music), null, s.music) { on -> viewModel.update { it.copy(music = on) } }
            SwitchRow(stringResource(R.string.settings_haptics), null, s.haptics) { on -> viewModel.update { it.copy(haptics = on) } }
        }

        Section(stringResource(R.string.settings_notifications)) {
            SwitchRow(stringResource(R.string.settings_notifications), stringResource(R.string.settings_notifications_hint), state.notifications) { on ->
                if (on && needsPermission(context)) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.setNotifications(on)
            }
        }

        Section(stringResource(R.string.settings_language)) {
            val current = AppLanguages.normalize(AppLanguages.current())
            LinkRow(stringResource(R.string.settings_language), languageName(current)) { languageDialog = true }
        }

        Section(stringResource(R.string.settings_rotation)) {
            ScreenRotation.entries.forEach { r ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = s.rotation == r, role = Role.RadioButton) { viewModel.update { it.copy(rotation = r) } },
                ) {
                    RadioButton(selected = s.rotation == r, onClick = null)
                    Spacer(Modifier.size(12.dp))
                    Text(
                        stringResource(
                            when (r) {
                                ScreenRotation.AUTO -> R.string.settings_rotation_auto
                                ScreenRotation.PORTRAIT -> R.string.settings_rotation_portrait
                                ScreenRotation.LANDSCAPE -> R.string.settings_rotation_landscape
                            },
                        ),
                        color = Cocoa,
                    )
                }
            }
        }

        Section(stringResource(R.string.settings_section_accessibility)) {
            SwitchRow(stringResource(R.string.settings_color_blind), stringResource(R.string.settings_color_blind_hint), s.colorBlind) { on ->
                viewModel.update { it.copy(colorBlind = on) }
            }
            SwitchRow(stringResource(R.string.settings_reduced_motion), stringResource(R.string.settings_reduced_motion_hint), s.reducedMotion) { on ->
                viewModel.update { it.copy(reducedMotion = on) }
            }
        }

        Section(stringResource(R.string.settings_section_privacy)) {
            if (state.privacyOptions) LinkRow(stringResource(R.string.settings_privacy_options), null, viewModel::privacyOptions)
            LinkRow(stringResource(R.string.settings_restore_purchases), null, viewModel::restorePurchases)
            LinkRow(stringResource(R.string.settings_privacy_policy), null) { open(context, Intent(Intent.ACTION_VIEW, Uri.parse(links.privacyPolicyUrl))) }
            val subject = stringResource(R.string.settings_support_subject, links.versionName)
            LinkRow(stringResource(R.string.settings_support), links.supportEmail) {
                open(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_EMAIL, arrayOf(links.supportEmail)).putExtra(Intent.EXTRA_SUBJECT, subject))
            }
        }

        if (debugTools) {
            Section("DEV") {
                Text("Force a live event", color = Strawberry, fontWeight = FontWeight.Bold)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf<EventTheme?>(null) + EventTheme.entries).forEach { t ->
                        OutlinedButton(
                            onClick = { viewModel.setDebugEvent(t) },
                            border = BorderStroke(2.dp, if (state.debugEvent == t) Strawberry else Color(0xFFEADBD0)),
                        ) { Text(t?.name ?: "OFF", fontSize = 11.sp) }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.settings_version, links.versionName),
            color = Cocoa.copy(alpha = 0.6f), fontSize = 12.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(16.dp))
    }

    if (languageDialog) {
        LanguageDialog(
            current = AppLanguages.normalize(AppLanguages.current()),
            onPick = { tag ->
                languageDialog = false
                AppLanguages.set(tag)
            },
            onDismiss = { languageDialog = false },
        )
    }
}

private fun needsPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No browser or mail app: nothing to open.
    }
}

@Composable
private fun languageName(tag: String): String = when (tag) {
    "" -> stringResource(R.string.settings_language_system)
    "en" -> stringResource(R.string.language_en)
    "es" -> stringResource(R.string.language_es)
    "pt-BR" -> stringResource(R.string.language_pt_br)
    "hi" -> stringResource(R.string.language_hi)
    "id" -> stringResource(R.string.language_id)
    "ru" -> stringResource(R.string.language_ru)
    "de" -> stringResource(R.string.language_de)
    "fr" -> stringResource(R.string.language_fr)
    "tr" -> stringResource(R.string.language_tr)
    else -> tag
}

@Composable
private fun LanguageDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (listOf("") + AppLanguages.tags).forEach { tag ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = tag == current, role = Role.RadioButton) { onPick(tag) },
                    ) {
                        RadioButton(selected = tag == current, onClick = null)
                        Spacer(Modifier.size(12.dp))
                        Text(languageName(tag), color = Cocoa)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.panel_close)) } },
    )
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(12.dp))
    Text(title, color = Strawberry, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp).semantics { heading() })
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { content() }
    }
}

@Composable
private fun SwitchRow(label: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = Cocoa, fontWeight = FontWeight.SemiBold)
            if (hint != null) Text(hint, color = Cocoa.copy(alpha = 0.7f), fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun LinkRow(label: String, value: String?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = Cocoa, fontWeight = FontWeight.SemiBold)
            if (value != null) Text(value, color = Cocoa.copy(alpha = 0.7f), fontSize = 12.sp)
        }
        Text("›", color = Cocoa, fontSize = 22.sp)
    }
}
