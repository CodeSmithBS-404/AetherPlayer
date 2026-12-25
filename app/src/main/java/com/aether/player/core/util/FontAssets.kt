package com.aether.player.core.util

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * Extracts bundled offline subtitle fonts from `assets/fonts/` into `filesDir/fonts/`
 * so `libmpv` / `libass` can render them natively via `sub-fonts-dir`.
 */
object FontAssets {

    private const val ASSET_DIR = "fonts"

    const val JETBRAINS_MONO_SEMIBOLD = "jetbrains_mono_semibold.ttf"
    const val JETBRAINS_MONO_BOLD = "jetbrains_mono_bold.ttf"
    const val GOOGLE_SANS_CODE_SEMIBOLD = "google_sans_code_semibold.ttf"
    const val DROID_SANS_BOLD = "droid_sans_bold.ttf"

    val bundledFiles: List<String> = listOf(
        JETBRAINS_MONO_SEMIBOLD,
        JETBRAINS_MONO_BOLD,
        GOOGLE_SANS_CODE_SEMIBOLD,
        DROID_SANS_BOLD,
    )

    fun fontsDir(context: Context): File = File(context.filesDir, "fonts").apply { mkdirs() }

    fun ensureExtracted(context: Context): File {
        val outDir = fontsDir(context)
        for (fileName in bundledFiles) {
            val dest = File(outDir, fileName)
            if (dest.isFile && dest.length() > 0L) continue
            runCatching {
                context.assets.open("$ASSET_DIR/$fileName").use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
        return outDir
    }
}
