package com.kuro.lite.feature.ritual.data

data class RitualAlarmTargets(
    val receiverClassName: String = "com.kuro.lite.ToothbrushAlarmReceiver",
    val showActivityClassName: String = "com.kuro.lite.MainActivity",
    val reminderReceiverClassName: String = "com.kuro.lite.RitualReminderReceiver"
)
