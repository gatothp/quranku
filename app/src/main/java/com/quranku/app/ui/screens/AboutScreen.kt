package com.quranku.app.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.quranku.app.BuildConfig
import com.quranku.app.R

/**
 * About screen — displays app version, description, and attribution credits.
 *
 * Back navigation is handled by the caller via BackHandler.
 */
@Composable
fun AboutScreen(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme == darkColorScheme()

    // Load the appropriate logo from assets
    var logo by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(isDark) {
        val assetName = if (isDark) "quranku-logo-text-dark.png" else "quranku-logo-text.png"
        try {
            val stream = context.assets.open(assetName)
            val bmp = BitmapFactory.decodeStream(stream)
            stream.close()
            if (bmp != null) logo = bmp.asImageBitmap()
        } catch (_: Exception) {}
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // ── Logo ──────────────────────────────────────────────────────
            logo?.let { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = stringResource(R.string.about_logo_desc),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .padding(bottom = 8.dp),
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text  = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            // ── Description ───────────────────────────────────────────────
            Text(
                text  = stringResource(R.string.about_description),
                style = MaterialTheme.typography.bodyMedium,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text  = stringResource(R.string.about_feedback_label),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text           = "https://s.id/quranku-feedback",
                style          = MaterialTheme.typography.bodyMedium,
                color          = MaterialTheme.colorScheme.primary,
                fontWeight     = FontWeight.Medium,
                textDecoration = TextDecoration.Underline,
                modifier       = Modifier.clickable {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://s.id/quranku-feedback"))
                    context.startActivity(intent)
                },
            )

            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            // ── Credits ───────────────────────────────────────────────────
            Text(
                text  = stringResource(R.string.about_credits_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            Spacer(Modifier.height(12.dp))

            Column(modifier = Modifier.padding(bottom = 12.dp)) {
                Text(
                    text       = "• " + stringResource(R.string.about_credit_quran_image),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text  = "Kompleks Percetakan Mushaf Al-Qur'an di Madinah",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            CreditItem(
                label = stringResource(R.string.about_credit_quran_text),
                url   = "https://api.quran.com/api/v4/quran/verses/uthmani",
            )
            CreditItem(
                label = stringResource(R.string.about_credit_translation_id),
                url   = "https://github.com/rioastamal/quran-text",
            )
            CreditItem(
                label = stringResource(R.string.about_credit_translation_en),
                url   = "https://quranyusufali.com/",
            )
            CreditItem(
                label = stringResource(R.string.about_credit_audio),
                url   = "https://everyayah.com/",
            )
            CreditItem(
                label = stringResource(R.string.about_credit_icons),
                url   = "https://icons8.com/",
            )

            Spacer(Modifier.height(32.dp))
        }
    }
}

/**
 * A single attribution row showing a label and a clickable URL that opens in the browser.
 */
@Composable
private fun CreditItem(
    label: String,
    url: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(modifier = modifier.padding(bottom = 12.dp)) {
        Text(
            text  = "• $label",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text  = url,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                context.startActivity(intent)
            },
        )
    }
}
