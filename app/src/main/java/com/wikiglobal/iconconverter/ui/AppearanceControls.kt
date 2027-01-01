package com.wikiglobal.iconconverter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun AppearanceControls() {
    val choose = LocalChooseAppearance.current
    val dark = isSystemInDarkTheme()
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        Appearance.entries.forEachIndexed { index, option ->
            if (index > 0) SettingsDivider()
            val active = LocalAppearance.current == option
            val palette = interfacePalette(option, dark)
            ListItem(
                headlineContent = { Text(if (option == Appearance.APPLE) "苹果 · Apple" else "莫奈 · Monet") },
                supportingContent = {
                    SecondaryText(if (option == Appearance.APPLE) "中性色与蓝色强调" else "跟随系统配色，旧版 Android 使用固定配色")
                },
                modifier = Modifier.heightIn(min = 48.dp).selectable(active, role = Role.RadioButton) { choose(option) },
                leadingContent = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(14.dp).background(palette.primary, CircleShape))
                        Box(Modifier.size(14.dp).background(palette.secondaryContainer, CircleShape))
                    }
                },
                trailingContent = { RadioButton(selected = active, onClick = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        SettingsDivider()
        SecondaryText("仅更改应用界面，不影响桌面图标。", Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    }
}
