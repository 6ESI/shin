package dev.shizzi.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shizzi.PortalBoard
import dev.shizzi.R
import dev.shizzi.ui.theme.ShizziTheme

/**
 * The hotspot's own settings: its network name and the devices it keeps out.
 * Both go through the helper and need a running session, since that is when
 * the hotspot is on. Experimental on Samsung.
 */
@Composable
fun NetworkSection() {
    val board by PortalBoard.state.collectAsState()
    val colors = ShizziTheme.colors
    var isRenaming by remember { mutableStateOf(false) }

    LaunchedEffect(board.isRunning) { if (board.isRunning) PortalBoard.refreshHotspot() }

    SettingsChoice(
        label = SettingsText(title = stringResource(R.string.network_name), subtitle = stringResource(R.string.network_name_hint)),
        value = board.hotspot.ssid ?: stringResource(R.string.network_name_unknown),
        onClick = { isRenaming = true },
    )

    Text(
        text = stringResource(R.string.network_blocked),
        color = colors.onSurface,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
    )
    if (board.hotspot.blocked.isEmpty()) {
        Text(
            text = stringResource(R.string.network_blocked_none),
            color = colors.onSurfaceMuted,
            fontSize = 14.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
    for (mac in board.hotspot.blocked) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(
                text = mac,
                color = colors.onSurface,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Ltr),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { PortalBoard.block(mac, blocked = false) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.network_unblock), color = if (colors.isDark) colors.tertiary else colors.primary)
            }
        }
    }

    if (!isRenaming) return

    var draft by remember { mutableStateOf(board.hotspot.ssid.orEmpty()) }
    ThemedBottomSheet(onDismiss = { isRenaming = false }) {
        Column {
            Text(
                text = stringResource(R.string.network_name),
                style = ShizziTheme.typography.heading,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.network_name_hint),
                style = ShizziTheme.typography.body,
                color = colors.onSurfaceMuted,
                modifier = Modifier.padding(top = ShizziTheme.spacing.sm, bottom = ShizziTheme.spacing.md),
            )
            ThemedTextField(
                value = draft,
                onValueChange = { updated -> draft = updated.replace("\n", "").take(MAX_SSID_LENGTH) },
                decoration = TextFieldDecoration(
                    placeholder = stringResource(R.string.network_name),
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Text),
                ),
            )
            Spacer(Modifier.height(ShizziTheme.spacing.md))
            Button(
                onClick = {
                    isRenaming = false
                    PortalBoard.rename(draft)
                },
                enabled = draft.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text(stringResource(R.string.network_rename), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(ShizziTheme.spacing.lg))
        }
    }
}

/** Shows, once, how a hotspot action went: done, did not work (with why), or no session. */
@Composable
fun PortalNotices() {
    val board by PortalBoard.state.collectAsState()
    val context = LocalContext.current
    val done = stringResource(R.string.notice_done)
    val needsSession = stringResource(R.string.notice_needs_session)
    val failedFormat = stringResource(R.string.notice_failed, "%s")

    LaunchedEffect(board.notice) {
        val notice = board.notice ?: return@LaunchedEffect
        val text = when {
            notice.isSuccess -> done
            notice.detail.isEmpty() -> needsSession
            else -> failedFormat.replace("%s", notice.detail.take(MAX_DETAIL))
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        PortalBoard.clearNotice()
    }
}

private const val MAX_SSID_LENGTH = 32
private const val MAX_DETAIL = 120
