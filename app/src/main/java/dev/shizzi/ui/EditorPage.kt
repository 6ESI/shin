package dev.shizzi.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.shizzi.BlockColor
import dev.shizzi.BlockKind
import dev.shizzi.BuiltinPart
import dev.shizzi.GuestBrowser
import dev.shizzi.GuestDevice
import dev.shizzi.GuestSystem
import dev.shizzi.PortalBlock
import dev.shizzi.PortalLanguage
import dev.shizzi.PortalLayout
import dev.shizzi.PortalLayoutStore
import dev.shizzi.PortalPageKind
import dev.shizzi.PortalPages
import dev.shizzi.PortalPiece
import dev.shizzi.PortalTheme
import dev.shizzi.R
import dev.shizzi.TextSize
import dev.shizzi.adding
import dev.shizzi.hiddenParts
import dev.shizzi.moving
import dev.shizzi.removing
import dev.shizzi.restoring
import dev.shizzi.updating
import dev.shizzi.ui.theme.ShizziTheme
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.launch

private val CardShape = RoundedCornerShape(16.dp)

/**
 * The guest-page editor: pick a page, see it as a guest would, and add text,
 * photos and videos anywhere between its parts. Every change is saved at once
 * and the running portal serves it from the next page load.
 */
@Composable
fun EditorPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // A small file read; done before the first frame so the preview finds the media folder.
    remember(context) { PortalLayoutStore.load(context) }
    LaunchedEffect(Unit) { PortalLayoutStore.ensurePosters() }

    val layout by PortalLayoutStore.layout.collectAsState()
    var page by remember { mutableStateOf(PortalPageKind.JOKE) }
    var editing by remember { mutableStateOf<PortalBlock?>(null) }
    var isImporting by remember { mutableStateOf(false) }
    var isConfirmingReset by remember { mutableStateOf(false) }
    val importFailed = stringResource(R.string.editor_import_failed)

    fun change(transform: (PortalLayout) -> PortalLayout) {
        scope.launch { PortalLayoutStore.update(transform) }
    }

    fun importInto(kind: BlockKind) = { uri: android.net.Uri? ->
        if (uri != null) {
            isImporting = true
            val target = page
            scope.launch {
                val name = PortalLayoutStore.importMedia(context, uri)
                isImporting = false
                if (name == null) {
                    Toast.makeText(context, importFailed, Toast.LENGTH_LONG).show()
                } else {
                    PortalLayoutStore.update { it.adding(target, PortalBlock(PortalBlock.newId(), kind, media = name)) }
                }
            }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), importInto(BlockKind.IMAGE))
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), importInto(BlockKind.VIDEO))

    val colors = ShizziTheme.colors
    Column(modifier = Modifier.fillMaxSize().background(colors.background).navigationBarsPadding()) {
        ScreenHeader(title = stringResource(R.string.editor_title), onBack = onBack, isHero = true)

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PageTabs(page = page, onPick = { page = it })
            Preview(layout = layout, page = page)

            EditorCard {
                Text(
                    text = stringResource(R.string.editor_parts),
                    color = colors.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                val pieces = layout.pieces(page)
                pieces.forEachIndexed { index, piece ->
                    PieceRow(
                        piece = piece,
                        canMoveUp = index > 0,
                        canMoveDown = index < pieces.lastIndex,
                        onUp = { change { it.moving(page, index, -1) } },
                        onDown = { change { it.moving(page, index, +1) } },
                        onEdit = (piece as? PortalPiece.Custom)?.block?.takeIf { it.kind != BlockKind.IMAGE }?.let { block -> { editing = block } },
                        onRemove = if (piece is PortalPiece.Builtin && !piece.part.isRemovable) null else ({ change { it.removing(page, index) } }),
                    )
                }
                for (part in layout.hiddenParts(page)) {
                    TextButton(onClick = { change { it.restoring(page, part) } }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, tint = colors.secondaryOnCard(), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.editor_show_again, partLabel(part)), color = colors.secondaryOnCard())
                    }
                }
            }

            EditorCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AddButton(Icons.Filled.TextFields, stringResource(R.string.editor_add_text), Modifier.weight(1f)) {
                        val block = PortalBlock(PortalBlock.newId(), BlockKind.TEXT)
                        editing = block
                    }
                    AddButton(Icons.Filled.Image, stringResource(R.string.editor_add_image), Modifier.weight(1f)) {
                        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    AddButton(Icons.Filled.Movie, stringResource(R.string.editor_add_video), Modifier.weight(1f)) {
                        pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }
                }
                if (isImporting) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                        CircularProgressIndicator(color = colors.primary, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(10.dp))
                        Text(stringResource(R.string.editor_importing), color = colors.onSurfaceMuted, fontSize = 14.sp)
                    }
                }
            }

            TextButton(onClick = { isConfirmingReset = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.editor_reset), color = colors.danger)
            }
        }
    }

    editing?.let { block ->
        val isNew = layout.pieces(page).none { it is PortalPiece.Custom && it.block.id == block.id }
        BlockDialog(
            block = block,
            onDismiss = { editing = null },
            onSave = { saved ->
                editing = null
                change { if (isNew) it.adding(page, saved) else it.updating(page, saved) }
            },
        )
    }

    if (isConfirmingReset) {
        AlertDialog(
            onDismissRequest = { isConfirmingReset = false },
            title = { Text(stringResource(R.string.editor_reset)) },
            text = { Text(stringResource(R.string.editor_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    isConfirmingReset = false
                    change { it.withPieces(page, PortalLayout.defaultPieces(page)) }
                }) { Text(stringResource(R.string.editor_remove), color = colors.danger) }
            },
            dismissButton = { TextButton(onClick = { isConfirmingReset = false }) { Text(stringResource(R.string.editor_cancel)) } },
        )
    }
}

@Composable
private fun dev.shizzi.ui.theme.ShizziColors.secondaryOnCard() = if (isDark) tertiary else primary

@Composable
private fun EditorCard(content: @Composable () -> Unit) {
    val colors = ShizziTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.surface)
            .border(1.dp, if (colors.isDark) colors.border else androidx.compose.ui.graphics.Color.Transparent, CardShape)
            .padding(14.dp),
    ) { content() }
}

@Composable
private fun PageTabs(page: PortalPageKind, onPick: (PortalPageKind) -> Unit) {
    val colors = ShizziTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainer)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (kind in listOf(PortalPageKind.LOGIN, PortalPageKind.JOKE)) {
            val isPicked = kind == page
            TextButton(
                onClick = { onPick(kind) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isPicked) colors.surface else androidx.compose.ui.graphics.Color.Transparent)
                    .semantics { role = Role.Tab },
            ) {
                Text(
                    text = stringResource(if (kind == PortalPageKind.LOGIN) R.string.editor_page_login else R.string.editor_page_joke),
                    color = if (isPicked) colors.onSurface else colors.onSurfaceMuted,
                    fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

/** The page drawn by the same code the guests get, from the files on this phone. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Preview(layout: PortalLayout, page: PortalPageKind) {
    val colors = ShizziTheme.colors
    val language = if (Locale.getDefault().language == "ar") PortalLanguage.ARABIC else PortalLanguage.ENGLISH
    val theme = if (colors.isDark) PortalTheme.DARK else PortalTheme.LIGHT
    val prefix = PortalLayoutStore.mediaDir()?.let { "file://${it.absolutePath}/" } ?: "/media/"
    val html = remember(layout, page, language, theme, prefix) { previewHtml(layout, page, language, theme, prefix) }
    val pageBackground = if (colors.isDark) 0xFF0B1120.toInt() else 0xFFEEF1F6.toInt()

    Column {
        Text(
            text = stringResource(R.string.editor_preview_hint),
            color = colors.onSurfaceMuted,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(460.dp)
                .clip(RoundedCornerShape(22.dp))
                .border(6.dp, if (colors.isDark) colors.border else colors.onSurface.copy(alpha = 0.85f), RoundedCornerShape(22.dp)),
        ) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = true
                        settings.mediaPlaybackRequiresUserGesture = true
                        setBackgroundColor(pageBackground)
                        // The preview is for looking: tapping Connect or a link goes nowhere.
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
                        }
                    }
                },
                update = { view ->
                    if (view.tag != html) {
                        view.tag = html
                        view.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null)
                    }
                },
                modifier = Modifier.fillMaxSize().padding(6.dp),
            )
        }
    }
}

private fun previewHtml(layout: PortalLayout, page: PortalPageKind, language: PortalLanguage, theme: PortalTheme, prefix: String): String =
    when (page) {
        PortalPageKind.LOGIN -> PortalPages.login(
            language,
            isWrong = false,
            theme = theme,
            extras = PortalPages.Extras(layout.login, mediaPrefix = prefix, isPreview = true),
        )
        PortalPageKind.JOKE -> {
            val now = Calendar.getInstance()
            val visit = PortalPages.Visit(
                address = "172.21.10.57",
                device = GuestDevice(GuestSystem.ANDROID, "12", "SM-G973F", GuestBrowser.CHROME),
                attempts = 3,
                hour = now.get(Calendar.HOUR_OF_DAY),
                minute = now.get(Calendar.MINUTE),
                name = "S10",
                modelName = "Galaxy S10",
                mac = "02:1a:2b:3c:4d:5e",
            )
            PortalPages.joke(language, visit, theme, PortalPages.Extras(layout.joke, mediaPrefix = prefix, isPreview = true))
        }
    }

@Composable
private fun PieceRow(
    piece: PortalPiece,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onEdit: (() -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    val colors = ShizziTheme.colors
    val isOwn = piece is PortalPiece.Custom
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isOwn) colors.primaryContainer.copy(alpha = if (colors.isDark) 0.55f else 0.6f) else colors.surfaceVariant)
            .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(pieceIcon(piece), contentDescription = null, tint = if (isOwn) colors.onPrimaryContainer else colors.onSurfaceMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(10.dp))
        Text(
            text = pieceLabel(piece),
            color = colors.onSurface,
            fontSize = 14.sp,
            fontWeight = if (isOwn) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        SmallAction(Icons.Filled.KeyboardArrowUp, stringResource(R.string.editor_move_up), enabled = canMoveUp, onClick = onUp)
        SmallAction(Icons.Filled.KeyboardArrowDown, stringResource(R.string.editor_move_down), enabled = canMoveDown, onClick = onDown)
        if (onEdit != null) SmallAction(Icons.Filled.Edit, stringResource(R.string.editor_edit), onClick = onEdit)
        if (onRemove != null) {
            SmallAction(Icons.Filled.Delete, stringResource(R.string.editor_remove), tint = colors.danger, onClick = onRemove)
        } else {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = colors.onSurfaceMuted.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SmallAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: androidx.compose.ui.graphics.Color = ShizziTheme.colors.onSurface,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = label, tint = if (enabled) tint else tint.copy(alpha = 0.3f), modifier = Modifier.size(22.dp))
    }
}

private fun pieceIcon(piece: PortalPiece): ImageVector = when (piece) {
    is PortalPiece.Builtin -> Icons.Filled.Lock
    is PortalPiece.Custom -> when (piece.block.kind) {
        BlockKind.TEXT -> Icons.Filled.TextFields
        BlockKind.IMAGE -> Icons.Filled.Image
        BlockKind.VIDEO -> Icons.Filled.Movie
    }
}

@Composable
private fun pieceLabel(piece: PortalPiece): String = when (piece) {
    is PortalPiece.Builtin -> partLabel(piece.part)
    is PortalPiece.Custom -> {
        val block = piece.block
        when (block.kind) {
            BlockKind.TEXT -> stringResource(
                R.string.editor_block_text,
                block.text.trim().replace("\n", " ").ifEmpty { stringResource(R.string.editor_empty_text) },
            )
            BlockKind.IMAGE -> stringResource(R.string.editor_block_image)
            BlockKind.VIDEO -> stringResource(if (block.hasSound) R.string.editor_block_video_sound else R.string.editor_block_video_quiet)
        }
    }
}

@Composable
private fun partLabel(part: BuiltinPart): String = stringResource(
    when (part) {
        BuiltinPart.LOGIN_HEADER -> R.string.editor_part_login_header
        BuiltinPart.LOGIN_CARD -> R.string.editor_part_login_card
        BuiltinPart.LOGIN_FOOT -> R.string.editor_part_login_foot
        BuiltinPart.JOKE_MEDIA -> R.string.editor_part_joke_media
        BuiltinPart.JOKE_PUNCHLINE -> R.string.editor_part_joke_punchline
        BuiltinPart.JOKE_ALERT -> R.string.editor_part_joke_alert
        BuiltinPart.JOKE_BACK -> R.string.editor_part_joke_back
    },
)

@Composable
private fun AddButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = ShizziTheme.colors
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, colors.primary),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.secondaryOnCard()),
        // Three buttons share a phone's width: the default 24 dp side padding cut "Photo" to "Pho".
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 8.dp),
        modifier = modifier.heightIn(min = 52.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
        Spacer(Modifier.size(5.dp))
        Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, softWrap = false)
    }
}

/** Edits one block: the words of a text, or how a video plays. */
@Composable
private fun BlockDialog(block: PortalBlock, onDismiss: () -> Unit, onSave: (PortalBlock) -> Unit) {
    val colors = ShizziTheme.colors
    var draft by remember(block.id) { mutableStateOf(block) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                stringResource(if (block.kind == BlockKind.VIDEO) R.string.editor_video_title else R.string.editor_text_title),
                color = colors.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (block.kind == BlockKind.TEXT) {
                    OutlinedTextField(
                        value = draft.text,
                        onValueChange = { draft = draft.copy(text = it.take(MAX_TEXT_LENGTH)) },
                        placeholder = { Text(stringResource(R.string.editor_text_hint)) },
                        minLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.onSurface,
                            unfocusedTextColor = colors.onSurface,
                            focusedBorderColor = colors.primary,
                            unfocusedBorderColor = colors.border,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ChoiceRow(
                        options = listOf(TextSize.SMALL to R.string.editor_size_small, TextSize.MEDIUM to R.string.editor_size_medium, TextSize.LARGE to R.string.editor_size_large),
                        picked = draft.size,
                        onPick = { draft = draft.copy(size = it) },
                    )
                    ChoiceRow(
                        options = listOf(
                            BlockColor.NORMAL to R.string.editor_color_normal,
                            BlockColor.RED to R.string.editor_color_red,
                            BlockColor.BLUE to R.string.editor_color_blue,
                            BlockColor.MUTED to R.string.editor_color_muted,
                        ),
                        picked = draft.color,
                        onPick = { draft = draft.copy(color = it) },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                        Checkbox(
                            checked = draft.isBold,
                            onCheckedChange = { draft = draft.copy(isBold = it) },
                            colors = CheckboxDefaults.colors(checkedColor = colors.primary),
                        )
                        Text(stringResource(R.string.editor_bold), color = colors.onSurface)
                    }
                } else {
                    SwitchLine(stringResource(R.string.editor_video_sound), draft.hasSound) { draft = draft.copy(hasSound = it) }
                    Text(stringResource(R.string.editor_video_sound_hint), color = colors.onSurfaceMuted, fontSize = 13.sp)
                    SwitchLine(stringResource(R.string.editor_video_loop), draft.loops) { draft = draft.copy(loops = it) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }, enabled = block.kind != BlockKind.TEXT || draft.text.isNotBlank()) {
                Text(stringResource(R.string.editor_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.editor_cancel)) } },
    )
}

@Composable
private fun <T> ChoiceRow(options: List<Pair<T, Int>>, picked: T, onPick: (T) -> Unit) {
    val colors = ShizziTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((value, label) in options) {
            FilterChip(
                selected = value == picked,
                onClick = { onPick(value) },
                label = { Text(stringResource(label)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.primaryContainer,
                    selectedLabelColor = colors.onPrimaryContainer,
                    labelColor = colors.onSurface,
                ),
            )
        }
    }
}

@Composable
private fun SwitchLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = ShizziTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, color = colors.onSurface, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = colors.primary, checkedThumbColor = colors.onPrimary),
        )
    }
}

private const val MAX_TEXT_LENGTH = 400
