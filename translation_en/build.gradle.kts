plugins {
    id("com.android.asset-pack")
}

/**
 * English translation pack — on-demand delivery.
 *
 * Downloaded only when the user selects English in the first-run translation checklist
 * or later from Settings.
 *
 * Expected assets structure (populate before release):
 *   src/main/assets/
 *   └── translation_en.db   – SQLite database with English (Sahih International) text
 *                             Schema: table `translations` (surat INT, ayat INT, text TEXT)
 *
 * TODO: generate translation_en.db from the source translation data and place it here.
 */
assetPack {
    packName.set("translation_en")
    dynamicDelivery {
        deliveryType.set("on-demand")
    }
}
