package dev.shizzi.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.semantics.Role
import dev.shizzi.PortalBoard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shizzi.PortalBoardState
import dev.shizzi.PortalGuestRow
import dev.shizzi.PortalOutcome
import dev.shizzi.PortalPasswords
import dev.shizzi.R
import dev.shizzi.SessionUiState
import dev.shizzi.ShizukuState
import dev.shizzi.UiStatus
import dev.shizzi.ui.theme.ShizziTheme
import kotlinx.coroutines.delay

/** What the owner can do from the home screen. */
data class HomeActions(
    val onToggle: () -> Unit,
    val onCancel: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenEasterEgg: () -> Unit,
    val onCloseInternet: () -> Unit,
    val onOpenEditor: () -> Unit,
    val onOpenVisitors: () -> Unit,
)

/** Where a session stands, in the words the home screen uses. */
private enum class PortalStage { OFF, STARTING, PORTAL, OPEN }

private fun stageOf(state: SessionUiState, board: PortalBoardState): PortalStage = when {
    state.status == UiStatus.LOADING || state.isRecovering -> PortalStage.STARTING
    state.status != UiStatus.CONNECTED -> PortalStage.OFF
    board.isInternetOpen -> PortalStage.OPEN
    else -> PortalStage.PORTAL
}

private val CardShape = RoundedCornerShape(16.dp)
private val ButtonShape = RoundedCornerShape(12.dp)

/**
 * The home screen in model A, the airport-style look of the guests' sign-in
 * page: a blue band with where the portal stands, then cards for starting and
 * stopping, the devices on the hotspot, and the two passwords.
 */
@Composable
fun HomePage(
    state: SessionUiState,
    board: PortalBoardState,
    passwords: PortalPasswords,
    actions: HomeActions,
) {
    val colors = ShizziTheme.colors
    val stage = stageOf(state, board)
    UnderHeroStatusBar()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState()),
    ) {
        HomeHero(state = state, stage = stage, onOpenSettings = actions.onOpenSettings)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = (-38).dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ControlCard(state = state, stage = stage, actions = actions)
            if (rememberWirelessDebugging()) SafetyNote()
            GuestsCard(guests = board.guests, isRunning = stage == PortalStage.PORTAL || stage == PortalStage.OPEN, isOpen = board.isInternetOpen, onOpenLog = actions.onOpenVisitors)
            PasswordsCard(passwords = passwords, onEdit = actions.onOpenSettings)
            EditorEntry(onOpen = actions.onOpenEditor)
        }

        StatusRow(state = state, onVersionClick = actions.onOpenEasterEgg)
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun EditorEntry(onOpen: () -> Unit) {
    val colors = ShizziTheme.colors
    Card {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(colors.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Brush, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.editor_title), color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.editor_card_hint), color = colors.onSurfaceMuted, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
            PrimaryAction(text = stringResource(R.string.editor_open), onClick = onOpen)
        }
    }
}

/** What the owner can do about one device: leave it a message, or cut it off the hotspot. */
@Composable
private fun GuestDialog(guest: PortalGuestRow, onDismiss: () -> Unit) {
    val colors = ShizziTheme.colors
    var note by remember(guest.address) { mutableStateOf(guest.note.orEmpty()) }
    var isConfirmingBlock by remember(guest.address) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Column {
                Text(guest.name ?: stringResource(R.string.home_guest_no_name), color = colors.onSurface)
                Text(
                    guest.address,
                    color = colors.onSurfaceMuted,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Ltr),
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.guest_dialog_message), color = colors.onSurface, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.guest_dialog_message_hint), color = colors.onSurfaceMuted, fontSize = 13.sp)
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(300) },
                    minLines = 2,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.onSurface,
                        unfocusedTextColor = colors.onSurface,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.border,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryAction(
                        text = stringResource(R.string.guest_dialog_send),
                        enabled = note.isNotBlank(),
                        onClick = {
                            PortalBoard.sendNote(guest.address, note)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (guest.note != null) {
                        TextButton(
                            onClick = {
                                PortalBoard.sendNote(guest.address, null)
                                onDismiss()
                            },
                            modifier = Modifier.heightIn(min = 52.dp),
                        ) { Text(stringResource(R.string.guest_dialog_remove_message), color = colors.danger) }
                    }
                }

                Divider()
                Text(stringResource(R.string.guest_dialog_block), color = colors.onSurface, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.guest_dialog_block_hint), color = colors.onSurfaceMuted, fontSize = 13.sp)
                val mac = guest.mac
                when {
                    mac == null -> Text(stringResource(R.string.guest_dialog_no_mac), color = colors.caution, fontSize = 13.sp)
                    !isConfirmingBlock -> DangerAction(text = stringResource(R.string.guest_dialog_block), onClick = { isConfirmingBlock = true })
                    else -> Button(
                        onClick = {
                            PortalBoard.block(mac, blocked = true)
                            onDismiss()
                        },
                        shape = ButtonShape,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.danger, contentColor = colors.surface),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text(stringResource(R.string.guest_dialog_block_confirm), fontWeight = FontWeight.Bold) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.guest_dialog_close)) } },
    )
}

@Composable
private fun HomeHero(state: SessionUiState, stage: PortalStage, onOpenSettings: () -> Unit) {
    val colors = ShizziTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.hero)
            .padding(start = 20.dp, end = 12.dp, bottom = 58.dp),
    ) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                color = colors.onHero,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            ShizziIconButton(
                icon = Icons.Filled.Settings,
                contentDescription = stringResource(R.string.settings),
                onClick = onOpenSettings,
                tint = colors.onHero,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
            Box(
                modifier = Modifier.size(56.dp).clip(CircleShape).background(colors.heroChip),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (stage == PortalStage.OFF) Icons.Filled.WifiOff else Icons.Filled.Wifi,
                    contentDescription = null,
                    tint = colors.onHero,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.size(14.dp))
            Column {
                Text(
                    text = stringResource(stageTitle(stage)),
                    color = colors.onHero,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 30.sp,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(stageSubtitle(stage)),
                    color = colors.onHeroMuted,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShizukuChip(state.shizukuState)
            if (stage == PortalStage.PORTAL || stage == PortalStage.OPEN) {
                HeroChip(text = stringResource(R.string.home_connected_count, state.clientCount))
            }
        }
    }
}

private fun stageTitle(stage: PortalStage) = when (stage) {
    PortalStage.OFF -> R.string.home_title_off
    PortalStage.STARTING -> R.string.home_title_starting
    PortalStage.PORTAL -> R.string.home_title_portal
    PortalStage.OPEN -> R.string.home_title_open
}

private fun stageSubtitle(stage: PortalStage) = when (stage) {
    PortalStage.OFF -> R.string.home_sub_off
    PortalStage.STARTING -> R.string.home_sub_starting
    PortalStage.PORTAL -> R.string.home_sub_portal
    PortalStage.OPEN -> R.string.home_sub_open
}

@Composable
private fun ShizukuChip(shizuku: ShizukuState) {
    val isReady = shizuku is ShizukuState.Ready
    val text = if (isReady) stringResource(R.string.home_shizuku_running) else stringResource(R.string.badge_shizuku_off)
    HeroChip(text = text, dot = if (isReady) Color(0xFF4ADE80) else Color(0xFFFBBF24))
}

@Composable
private fun HeroChip(text: String, dot: Color? = null) {
    val colors = ShizziTheme.colors
    Row(
        modifier = Modifier
            .heightIn(min = 30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(colors.heroChip)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.size(6.dp))
        }
        Text(text = text, color = colors.onHero, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, isRaised: Boolean = false, content: @Composable () -> Unit) {
    val colors = ShizziTheme.colors
    val edge = if (colors.isDark) colors.border else Color.Transparent
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isRaised) Modifier.shadow(10.dp, CardShape, ambientColor = colors.shadow, spotColor = colors.shadow) else Modifier)
            .clip(CardShape)
            .background(colors.surface)
            .border(1.dp, edge, CardShape),
    ) {
        content()
    }
}

@Composable
private fun ControlCard(state: SessionUiState, stage: PortalStage, actions: HomeActions) {
    val colors = ShizziTheme.colors

    Card(isRaised = true) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (stage) {
                PortalStage.OFF -> {
                    PrimaryAction(
                        text = stringResource(R.string.home_start),
                        enabled = state.canStart,
                        onClick = actions.onToggle,
                    )
                    Text(
                        text = stringResource(R.string.home_start_hint),
                        color = colors.onSurfaceMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }

                PortalStage.STARTING -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(color = colors.primary, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.size(12.dp))
                        Text(text = stringResource(R.string.home_title_starting), color = colors.onSurface, fontSize = 16.sp)
                    }
                    TextButton(onClick = actions.onCancel, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(text = stringResource(R.string.cancel), color = colors.onSurfaceMuted, fontSize = 15.sp)
                    }
                }

                PortalStage.PORTAL -> {
                    InternetRow(isOpen = false)
                    DangerAction(text = stringResource(R.string.home_stop), onClick = actions.onToggle)
                }

                PortalStage.OPEN -> {
                    InternetRow(isOpen = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryAction(
                            text = stringResource(R.string.home_close_internet),
                            onClick = actions.onCloseInternet,
                            modifier = Modifier.weight(1f),
                        )
                        DangerAction(
                            text = stringResource(R.string.home_stop_short),
                            onClick = actions.onToggle,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (stage != PortalStage.OFF && (state.isVpnBound || state.isVpnBypassed)) {
                VpnChip(isBypassed = state.isVpnBypassed)
            }
        }
    }
}

@Composable
private fun InternetRow(isOpen: Boolean) {
    val colors = ShizziTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isOpen) colors.goodContainer else colors.surfaceVariant)
                .border(1.dp, if (isOpen) Color.Transparent else colors.divider, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isOpen) Icons.Filled.LockOpen else Icons.Filled.Lock,
                contentDescription = null,
                tint = if (isOpen) colors.good else colors.onSurfaceMuted,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.size(12.dp))
        Column {
            Text(
                text = stringResource(if (isOpen) R.string.home_internet_open else R.string.home_internet_closed),
                color = colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(if (isOpen) R.string.home_internet_open_hint else R.string.home_internet_closed_hint),
                color = colors.onSurfaceMuted,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun PrimaryAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true) {
    val colors = ShizziTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = ButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            disabledContainerColor = colors.divider,
            disabledContentColor = colors.onSurfaceMuted,
        ),
        modifier = modifier.heightIn(min = 52.dp),
    ) {
        Text(text = text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DangerAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth()) {
    val colors = ShizziTheme.colors
    OutlinedButton(
        onClick = onClick,
        shape = ButtonShape,
        border = BorderStroke(1.5.dp, colors.dangerEdge),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
        modifier = modifier.heightIn(min = 52.dp),
    ) {
        Text(text = text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

/** Wireless debugging lets anyone on the same network take over an unpatched phone (CVE-2026-0073). */
@Composable
private fun SafetyNote() {
    val colors = ShizziTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cautionContainer)
            .border(1.dp, colors.cautionEdge, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.caution, modifier = Modifier.size(20.dp).padding(top = 2.dp))
        Spacer(Modifier.size(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(text = stringResource(R.string.home_safety_title), color = colors.caution, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(text = stringResource(R.string.home_safety_body), color = colors.onSurface, fontSize = 13.sp, lineHeight = 20.sp)
        }
    }
}

/** Reads the phone's wireless-debugging switch now and every few seconds while the screen shows. */
@Composable
private fun rememberWirelessDebugging(): Boolean {
    val context = LocalContext.current
    var isOn by remember { mutableStateOf(isWirelessDebuggingOn(context)) }
    LaunchedEffect(context) {
        while (true) {
            isOn = isWirelessDebuggingOn(context)
            delay(5_000)
        }
    }
    return isOn
}

private fun isWirelessDebuggingOn(context: Context): Boolean =
    runCatching { Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1 }.getOrDefault(false)

@Composable
private fun SectionTitle(text: String, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = ShizziTheme.colors.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing?.invoke()
    }
}

private const val NameColumn = 1.25f
private const val AddressColumn = 1f
private const val MacColumn = 1.35f

/**
 * The devices on the hotspot as a table, like the phone's and Windows' own
 * hotspot lists: device name, IP address, physical address (MAC). Tapping a
 * row opens what the owner can do about that device.
 */
@Composable
private fun GuestsCard(guests: List<PortalGuestRow>, isRunning: Boolean, isOpen: Boolean, onOpenLog: () -> Unit) {
    val colors = ShizziTheme.colors
    var openedAddress by remember { mutableStateOf<String?>(null) }
    val shown = if (isRunning) guests else emptyList()
    Card {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
            SectionTitle(text = stringResource(R.string.guests_count, shown.size)) {
                TextButton(onClick = onOpenLog, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.guests_open_log), color = colors.secondaryLink(), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(modifier = Modifier.padding(end = 8.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TableHead(stringResource(R.string.guests_col_name), Modifier.weight(NameColumn))
                    TableHead(stringResource(R.string.guests_col_ip), Modifier.weight(AddressColumn))
                    TableHead(stringResource(R.string.guests_col_mac), Modifier.weight(MacColumn))
                }
                Box(Modifier.fillMaxWidth().height(1.5.dp).background(colors.onSurfaceMuted.copy(alpha = 0.5f)))
                if (shown.isEmpty()) {
                    Text(
                        text = stringResource(R.string.home_guests_empty),
                        color = colors.onSurfaceMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                } else {
                    shown.forEachIndexed { index, guest ->
                        if (index > 0) Divider()
                        GuestRow(guest = guest, isOpen = isOpen, onClick = { openedAddress = guest.address })
                    }
                    Text(
                        text = stringResource(R.string.guests_tap_hint),
                        color = colors.onSurfaceMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }

    shown.firstOrNull { it.address == openedAddress }?.let { guest ->
        GuestDialog(guest = guest, onDismiss = { openedAddress = null })
    }
}

@Composable
private fun TableHead(text: String, modifier: Modifier) {
    Text(
        text = text,
        color = ShizziTheme.colors.onSurfaceMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(horizontal = 2.dp),
    )
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(ShizziTheme.colors.divider))
}

@Composable
private fun GuestRow(guest: PortalGuestRow, isOpen: Boolean, onClick: () -> Unit) {
    val colors = ShizziTheme.colors
    // Addresses are laid out left to right (an RTL line would scramble 7e:27:ae…), and
    // lined up with their Arabic column heading on the right.
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val ltr = androidx.compose.ui.text.TextStyle(
        textDirection = TextDirection.Ltr,
        textAlign = if (isRtl) androidx.compose.ui.text.style.TextAlign.Right else androidx.compose.ui.text.style.TextAlign.Left,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(NameColumn).padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = guest.name ?: stringResource(R.string.home_guest_no_name),
                color = if (guest.name == null) colors.onSurfaceMuted else colors.onSurface,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            GuestStatus(guest = guest, isOpen = isOpen)
            if (guest.note != null) {
                Text(
                    text = stringResource(R.string.home_guest_has_note),
                    color = colors.secondaryLink(),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Text(
            text = guest.address,
            color = colors.onSurface,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            style = ltr,
            modifier = Modifier.weight(AddressColumn).padding(horizontal = 2.dp),
        )
        Text(
            text = guest.mac ?: "—",
            color = colors.onSurface,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            style = ltr,
            modifier = Modifier.weight(MacColumn).padding(horizontal = 2.dp),
        )
    }
}

private fun guestIcon(guest: PortalGuestRow): ImageVector {
    val name = guest.name.orEmpty().lowercase()
    val isComputer = listOf("desktop", "laptop", "pc", "mac", "book").any { it in name }
    return if (isComputer) Icons.Filled.Computer else Icons.Filled.Smartphone
}

@Composable
private fun GuestStatus(guest: PortalGuestRow, isOpen: Boolean) {
    val colors = ShizziTheme.colors
    val (text, fg, bg) = when {
        isOpen -> Triple(stringResource(R.string.home_guest_online), colors.good, colors.goodContainer)
        guest.lastOutcome == PortalOutcome.JOKE -> Triple(stringResource(R.string.home_guest_saw_joke), colors.danger, colors.dangerContainer)
        guest.lastOutcome == PortalOutcome.WRONG ->
            Triple(pluralStringResource(R.plurals.home_guest_wrong, guest.tries, guest.tries), colors.caution, colors.cautionContainer)
        else -> Triple(stringResource(R.string.home_guest_waiting), colors.onSurfaceMuted, colors.surfaceVariant)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun PasswordsCard(passwords: PortalPasswords, onEdit: () -> Unit) {
    val colors = ShizziTheme.colors
    Card {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
            SectionTitle(text = stringResource(R.string.home_passwords)) {
                TextButton(onClick = onEdit, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(text = stringResource(R.string.home_edit), color = colors.secondaryLink(), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            PasswordLine(label = stringResource(R.string.home_joke_password), value = passwords.joke, isSecret = false)
            PasswordLine(label = stringResource(R.string.home_internet_password), value = passwords.internet, isSecret = true)
        }
    }
}

/** The blue that reads as a link on cards: the button blue in light, a lighter one on dark cards. */
private fun dev.shizzi.ui.theme.ShizziColors.secondaryLink(): Color = if (isDark) tertiary else primary

@Composable
private fun PasswordLine(label: String, value: String, isSecret: Boolean) {
    val colors = ShizziTheme.colors
    Column(modifier = Modifier.padding(end = 8.dp)) {
        Divider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, color = colors.onSurfaceMuted, fontSize = 14.sp, modifier = Modifier.weight(1f))
            val shown = when {
                value.isEmpty() -> stringResource(R.string.home_password_off)
                isSecret -> "•".repeat(value.length.coerceIn(4, 8))
                else -> value
            }
            Text(
                text = shown,
                color = colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = if (value.isEmpty()) FontFamily.Default else FontFamily.Monospace,
                style = androidx.compose.ui.text.TextStyle(textDirection = if (value.isEmpty()) TextDirection.Content else TextDirection.Ltr),
            )
        }
    }
}
