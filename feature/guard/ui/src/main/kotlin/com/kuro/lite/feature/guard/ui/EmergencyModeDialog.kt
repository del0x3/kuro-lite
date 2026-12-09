package com.kuro.lite.feature.guard.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kuro.lite.core.designsystem.component.KuroButtonStyle
import com.kuro.lite.core.designsystem.component.KuroHairlineCard
import com.kuro.lite.core.designsystem.component.KuroTactileButton
import com.kuro.lite.core.designsystem.theme.KuroColors
import com.kuro.lite.core.designsystem.theme.KuroTypography
import com.kuro.lite.core.domain.AlarmMathChallenge

@Composable
fun EmergencyModeDialog(
    onDismiss: () -> Unit,
    onActivated: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val problem = remember { AlarmMathChallenge.generate(1).first() }
    var answerInput by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        KuroHairlineCard(
            containerColor = KuroColors.InkSurface,
            accentBorderColor = KuroColors.Vermilion
        ) {
            Text(
                text = "Аварийный режим · 5 мин",
                style = KuroTypography.EditorialDisplay.copy(fontSize = 20.sp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Временно откроет приложения на 5 минут. Защита настроек сохранится.",
                fontSize = 13.sp,
                color = KuroColors.Ash,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "${problem.a} × ${problem.b} = ?",
                style = KuroTypography.EditorialTime.copy(
                    fontSize = 38.sp,
                    color = KuroColors.Washi
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = answerInput,
                onValueChange = {
                    answerInput = it.filter(Char::isDigit)
                    isError = false
                },
                label = { Text("Ответ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = isError,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = KuroColors.Vermilion,
                    unfocusedBorderColor = KuroColors.HairlineTop,
                    focusedTextColor = KuroColors.Washi,
                    unfocusedTextColor = KuroColors.Washi
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (isError) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Неверно",
                    fontSize = 12.sp,
                    color = KuroColors.VermilionGlow
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            KuroTactileButton(
                text = "Активировать",
                style = KuroButtonStyle.Primary,
                onClick = {
                    if (AlarmMathChallenge.isCorrect(problem, answerInput)) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onActivated()
                    } else {
                        isError = true
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Отмена", color = KuroColors.Ash)
            }
        }
    }
}
