package dev.shizzi.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import dev.shizzi.PortalPasswords
import dev.shizzi.ui.theme.ShizziTheme
import java.util.Locale

/** The two passwords guests can type on the sign-in page. */
@Composable
fun PortalSection(
    passwords: PortalPasswords,
    onSetJokePassword: (String) -> Unit,
    onSetInternetPassword: (String) -> Unit,
) {
    val text = PortalUiText.current()

    PasswordSetting(
        title = text.jokeTitle,
        hint = text.jokeHint,
        value = passwords.joke,
        emptyValue = text.off,
        onSave = onSetJokePassword,
    )
    PasswordSetting(
        title = text.internetTitle,
        hint = text.internetHint,
        value = passwords.internet,
        emptyValue = text.off,
        onSave = onSetInternetPassword,
    )
}

@Composable
private fun PasswordSetting(
    title: String,
    hint: String,
    value: String,
    emptyValue: String,
    onSave: (String) -> Unit,
) {
    var isEditorOpen by remember { mutableStateOf(false) }

    SettingsChoice(
        label = SettingsText(title = title, subtitle = hint),
        value = value.ifEmpty { emptyValue },
        onClick = { isEditorOpen = true },
    )

    if (!isEditorOpen) return

    var draft by remember { mutableStateOf(value) }
    ThemedBottomSheet(onDismiss = { isEditorOpen = false }) {
        Column {
            Text(
                text = title,
                style = ShizziTheme.typography.heading,
                color = ShizziTheme.colors.onSurface,
            )
            Text(
                text = hint,
                style = ShizziTheme.typography.body,
                color = ShizziTheme.colors.onSurfaceMuted,
                modifier = Modifier.padding(top = ShizziTheme.spacing.sm, bottom = ShizziTheme.spacing.md),
            )
            // Saved on every edit, like the DNS field, so closing the sheet keeps it.
            ThemedTextField(
                value = draft,
                onValueChange = { updated ->
                    val cleaned = updated.replace("\n", "").take(MAX_PASSWORD_LENGTH)
                    draft = cleaned
                    onSave(cleaned)
                },
                decoration = TextFieldDecoration(
                    placeholder = PortalUiText.current().placeholder,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Text),
                ),
            )
            Spacer(Modifier.height(ShizziTheme.spacing.lg))
        }
    }
}

private const val MAX_PASSWORD_LENGTH = 64

/** Words for the portal settings, in Arabic or English by the phone's language. */
class PortalUiText private constructor(
    val section: String,
    val jokeTitle: String,
    val jokeHint: String,
    val internetTitle: String,
    val internetHint: String,
    val off: String,
    val placeholder: String,
) {
    companion object {
        fun current(): PortalUiText =
            if (Locale.getDefault().language == "ar") ARABIC else ENGLISH

        private val ARABIC = PortalUiText(
            section = "بوابة الدخول",
            jokeTitle = "كلمة سر النكتة",
            jokeHint = "تُظهر للضيف صفحة القط",
            internetTitle = "كلمة سر الإنترنت",
            internetHint = "تفتح الإنترنت لكل المتصلين، وتحتاج بيانات الجوال",
            off = "متوقفة",
            placeholder = "اكتب كلمة السر",
        )

        private val ENGLISH = PortalUiText(
            section = "Sign-in portal",
            jokeTitle = "Joke password",
            jokeHint = "Shows the guest the cat page",
            internetTitle = "Internet password",
            internetHint = "Opens the internet for everyone connected; needs mobile data",
            off = "Off",
            placeholder = "Type the password",
        )
    }
}
