package com.kuro.lite.feature.guard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuro.lite.core.designsystem.component.KuroButtonStyle
import com.kuro.lite.core.designsystem.component.KuroTactileButton
import com.kuro.lite.core.designsystem.theme.KuroColors

@Composable
fun GuardSetupControls(
    isAccessibilityRunning: Boolean,
    isAdminActive: Boolean,
    removalStatusText: String?,
    onEnableAccessibility: () -> Unit,
    onEnableAdmin: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isAccessibilityRunning && isAdminActive && removalStatusText == null) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!isAccessibilityRunning) {
            KuroTactileButton(
                text = "Включить защиту",
                style = KuroButtonStyle.Primary,
                onClick = onEnableAccessibility,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (!isAdminActive) {
            KuroTactileButton(
                text = "Включить защиту от удаления",
                style = KuroButtonStyle.Amber,
                onClick = onEnableAdmin,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (removalStatusText != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = KuroColors.AmberContainer,
                border = BorderStroke(1.dp, KuroColors.Amber.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = removalStatusText,
                    fontSize = 12.sp,
                    color = KuroColors.Amber,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }
        }
    }
}
