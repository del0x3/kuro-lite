package com.kuro.lite.feature.ritual.domain

object RitualPolicy {
    fun formatMasked(raw: String?): String? {
        val saved = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val tail = if (saved.length <= 4) saved else saved.takeLast(4)
        return "••••$tail"
    }

    fun hasDoubleMorningScan(paste: String?, shampoo: String?): Boolean {
        val p = paste?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val s = shampoo?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return p != s
    }

    fun requiredBarcodesForSlot(
        slot: String,
        paste: String?,
        shampoo: String?
    ): List<BarcodeRequirement> {
        val normalizedPaste = paste?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedShampoo = shampoo?.trim()?.takeIf { it.isNotEmpty() }
        return when (slot) {
            RitualSlots.SLOT_EVENING -> buildList {
                if (normalizedPaste != null) {
                    add(
                        BarcodeRequirement(
                            id = RitualSlots.TARGET_PASTE,
                            label = "Зубная паста",
                            value = normalizedPaste,
                            masked = formatMasked(normalizedPaste)!!
                        )
                    )
                }
            }

            RitualSlots.SLOT_MORNING, RitualSlots.SLOT_TEST -> buildList {
                if (normalizedPaste != null) {
                    add(
                        BarcodeRequirement(
                            id = RitualSlots.TARGET_PASTE,
                            label = "Зубная паста",
                            value = normalizedPaste,
                            masked = formatMasked(normalizedPaste)!!
                        )
                    )
                }
                if (normalizedShampoo != null && normalizedShampoo != normalizedPaste) {
                    add(
                        BarcodeRequirement(
                            id = RitualSlots.TARGET_SHAMPOO,
                            label = "Шампунь / гель",
                            value = normalizedShampoo,
                            masked = formatMasked(normalizedShampoo)!!
                        )
                    )
                }
            }

            else -> buildList {
                if (normalizedPaste != null) {
                    add(
                        BarcodeRequirement(
                            id = RitualSlots.TARGET_PASTE,
                            label = "Зубная паста",
                            value = normalizedPaste,
                            masked = formatMasked(normalizedPaste)!!
                        )
                    )
                }
            }
        }
    }
}
