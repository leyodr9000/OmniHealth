package com.omnihealth.app

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.Card as MaterialCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class TextRole { ScreenTitle, SectionTitle, ItemTitle, Body }

@Composable
internal fun StyleText(text: String, isMiuix: Boolean, modifier: Modifier = Modifier, role: TextRole = TextRole.Body) {
    if (isMiuix) {
        val style = when (role) {
            TextRole.ScreenTitle -> MiuixTheme.textStyles.title1
            TextRole.SectionTitle -> MiuixTheme.textStyles.title3
            TextRole.ItemTitle -> MiuixTheme.textStyles.title4
            TextRole.Body -> MiuixTheme.textStyles.body1
        }
        MiuixText(text = text, modifier = modifier, style = style)
    } else {
        val style: TextStyle = when (role) {
            TextRole.ScreenTitle -> MaterialTheme.typography.headlineMedium
            TextRole.SectionTitle -> MaterialTheme.typography.titleLarge
            TextRole.ItemTitle -> MaterialTheme.typography.titleMedium
            TextRole.Body -> MaterialTheme.typography.bodyMedium
        }
        MaterialText(text = text, modifier = modifier, style = style)
    }
}

@Composable
internal fun StyleCard(isMiuix: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (isMiuix) MiGroup(modifier = modifier, content = content) else MaterialCard(modifier = modifier, colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), content = content)
}

@Composable
internal fun StyleButton(text: String, isMiuix: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (isMiuix) {
        MiuixTextButton(text=text,onClick=onClick,enabled=enabled,modifier=modifier,colors=top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColorsPrimary())
    } else {
        val interaction = remember { MutableInteractionSource() }
        MaterialButton(onClick = onClick, enabled = enabled, modifier = modifier.motionPress(interaction, MotionTokens.buttonTapScale), interactionSource = interaction) { MaterialText(text) }
    }
}

@Composable
internal fun StyleTextButton(text: String, isMiuix: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    if (isMiuix) MiuixTextButton(text = text, onClick = onClick, enabled = enabled, modifier = modifier)
    else {
        val interaction = remember { MutableInteractionSource() }
        MaterialTextButton(onClick = onClick, enabled = enabled, modifier = modifier.motionPress(interaction, MotionTokens.buttonTapScale), interactionSource = interaction) { MaterialText(text) }
    }
}



