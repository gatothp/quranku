plugins {
    id("com.android.asset-pack")
}

/**
 * Indonesian translation pack — on-demand delivery.
 *
 * Downloaded only when the user selects Indonesian in the first-run translation checklist
 * or later from Settings.
 *
 * Expected assets structure (populate before release):
 *   src/main/assets/
 *   └── translation_id.db   – SQLite database with Indonesian (Kemenag) text
 *                             Schema: table `translations` (surat INT, ayat INT, text TEXT)
 *
 * TODO: generate translation_id.db from files/terjemahan/kemenag/ and place it here.
 * The existing app/src/main/assets/translations.db currently contains this data.
 */
assetPack {
    packName.set("translation_id")
    dynamicDelivery {
        deliveryType.set("on-demand")
    }
}
