package dev.shizzi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shizzi.GuestBrowser
import dev.shizzi.GuestDevice
import dev.shizzi.GuestSystem
import dev.shizzi.PortalLanguage
import dev.shizzi.PortalPages
import dev.shizzi.R
import dev.shizzi.VisitorLog
import dev.shizzi.VisitorRecord
import dev.shizzi.guestNameOf
import dev.shizzi.ui.theme.ShizziTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CardShape = RoundedCornerShape(16.dp)

/**
 * Everything the portal saved about each device that joined, newest first,
 * kept on this phone only. The owner can delete one device or the whole log.
 */
@Composable
fun VisitorsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    remember(context) { VisitorLog.load(context) }
    val log by VisitorLog.state.collectAsState()
    val colors = ShizziTheme.colors
    var deleting by remember { mutableStateOf<VisitorRecord?>(null) }
    var isClearing by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(colors.background).navigationBarsPadding()) {
        ScreenHeader(title = stringResource(R.string.visitors_title), onBack = onBack, isHero = true)

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.visitors_hint), color = colors.onSurfaceMuted, fontSize = 13.sp, lineHeight = 19.sp)
            Text(
                stringResource(R.string.visitors_count, log.records.size),
                color = colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )

            if (log.records.isEmpty()) {
                Text(
                    stringResource(R.string.visitors_empty),
                    color = colors.onSurfaceMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                )
            }

            for (record in log.records) {
                VisitorCard(record = record, onDelete = { deleting = record })
            }

            if (log.records.isNotEmpty()) {
                TextButton(onClick = { isClearing = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.visitors_clear), color = colors.danger, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    deleting?.let { record ->
        ConfirmDialog(
            text = stringResource(R.string.visitors_delete_confirm),
            onConfirm = {
                VisitorLog.remove(record.key)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
    if (isClearing) {
        ConfirmDialog(
            text = stringResource(R.string.visitors_clear_confirm),
            onConfirm = {
                VisitorLog.clear()
                isClearing = false
            },
            onDismiss = { isClearing = false },
        )
    }
}

@Composable
private fun ConfirmDialog(text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val colors = ShizziTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        text = { Text(text, color = colors.onSurface) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.visitors_delete_yes), color = colors.danger, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.editor_cancel)) } },
    )
}

@Composable
private fun VisitorCard(record: VisitorRecord, onDelete: () -> Unit) {
    val colors = ShizziTheme.colors
    var isOpen by remember(record.key) { mutableStateOf(false) }
    val name = guestNameOf(record.hostname)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ltr = TextStyle(textDirection = TextDirection.Ltr, textAlign = if (isRtl) TextAlign.Right else TextAlign.Left)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.surface)
            .border(1.dp, if (colors.isDark) colors.border else Color.Transparent, CardShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { isOpen = !isOpen }
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = name ?: stringResource(R.string.home_guest_no_name),
                    color = if (name == null) colors.onSurfaceMuted else colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = record.addresses.lastOrNull().orEmpty() + "   " + (record.mac ?: "—"),
                    color = colors.onSurfaceMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    style = ltr,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.visitor_last_seen) + ": " + formatMoment(record.lastSeen),
                    color = colors.onSurfaceMuted,
                    fontSize = 12.sp,
                )
            }
            Icon(
                imageVector = if (isOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.onSurfaceMuted,
            )
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.visitors_delete), tint = colors.danger)
            }
        }

        if (isOpen) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val unknown = stringResource(R.string.visitor_unknown)
                Field(stringResource(R.string.guests_col_name), record.hostname ?: unknown, isLtr = record.hostname != null)
                Field(stringResource(R.string.guests_col_mac), record.mac ?: unknown, isLtr = record.mac != null, isMono = true)
                Field(stringResource(R.string.visitor_addresses), record.addresses.joinToString("  ").ifEmpty { unknown }, isLtr = true, isMono = true)
                Field(stringResource(R.string.visitor_model), modelText(record).ifEmpty { unknown }, isLtr = modelText(record).isNotEmpty())
                Field(stringResource(R.string.visitor_system), systemText(record) ?: unknown)
                Field(stringResource(R.string.visitor_language), record.language.ifEmpty { unknown }, isLtr = record.language.isNotEmpty())
                Field(stringResource(R.string.visitor_first_seen), formatMoment(record.firstSeen), isLtr = true)
                Field(stringResource(R.string.visitor_last_seen), formatMoment(record.lastSeen), isLtr = true)
                Field(stringResource(R.string.visitor_visits), record.visits.toString())
                Field(stringResource(R.string.visitor_pages), record.pageViews.toString())
                Field(stringResource(R.string.visitor_tries), record.wrongTries.toString())
                Field(stringResource(R.string.visitor_jokes), record.jokeViews.toString())
                Field(
                    stringResource(R.string.visitor_internet),
                    if (record.internetOpenedAt == 0L) stringResource(R.string.visitor_never) else formatMoment(record.internetOpenedAt),
                    isLtr = record.internetOpenedAt != 0L,
                )
                if (record.userAgents.isNotEmpty()) {
                    Text(stringResource(R.string.visitor_agents), color = colors.onSurfaceMuted, fontSize = 12.sp)
                    for (agent in record.userAgents.reversed()) {
                        Text(
                            text = agent,
                            color = colors.onSurface,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 15.sp,
                            style = TextStyle(textDirection = TextDirection.Ltr),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceVariant)
                                .padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, isLtr: Boolean = false, isMono: Boolean = false) {
    val colors = ShizziTheme.colors
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(verticalAlignment = Alignment.Top) {
        Text(label, color = colors.onSurfaceMuted, fontSize = 13.sp, modifier = Modifier.weight(0.9f))
        Spacer(Modifier.size(8.dp))
        Text(
            text = value,
            color = colors.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (isMono) FontFamily.Monospace else FontFamily.Default,
            style = if (isLtr) {
                TextStyle(textDirection = TextDirection.Ltr, textAlign = if (isRtl) TextAlign.Right else TextAlign.Left)
            } else {
                TextStyle.Default
            },
            modifier = Modifier.weight(1.4f),
        )
    }
}

/** The name the model is sold under, with its code when the two differ. */
private fun modelText(record: VisitorRecord): String = when {
    record.modelName.isNotEmpty() && record.model.isNotEmpty() && record.modelName != record.model -> "${record.modelName} (${record.model})"
    record.modelName.isNotEmpty() -> record.modelName
    else -> record.model
}

private fun systemText(record: VisitorRecord): String? {
    val device = GuestDevice(
        system = GuestSystem.entries.firstOrNull { it.name == record.system },
        systemVersion = record.systemVersion,
        model = record.model,
        browser = GuestBrowser.entries.firstOrNull { it.name == record.browser },
    )
    val language = if (Locale.getDefault().language == "ar") PortalLanguage.ARABIC else PortalLanguage.ENGLISH
    return PortalPages.describeDevice(device, language)
}

/** Western digits whatever the phone's language, as the owner asked. */
private fun formatMoment(millis: Long): String =
    if (millis == 0L) "—" else SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.US).format(Date(millis))
