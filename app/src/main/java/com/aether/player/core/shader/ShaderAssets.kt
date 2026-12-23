package com.aether.player.core.shader

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * Extracts bundled open-source GLSL upscaling shaders from `assets/shaders/`
 * into `filesDir/shaders/` once so `libmpv` can load them directly via POSIX path.
 */
object ShaderAssets {

    private const val ASSET_DIR = "shaders"

    const val CAS = "CAS.glsl"
    const val FSR = "FSR.glsl"
    const val ANIME_RESTORE = "Anime4K_Restore_CNN_S.glsl"
    const val ANIME_UPSCALE = "Anime4K_Upscale_CNN_x2_S.glsl"

    private val bundledFiles = listOf(CAS, FSR, ANIME_RESTORE, ANIME_UPSCALE)

    fun ensureExtracted(context: Context): File {
        val outDir = File(context.filesDir, "shaders").apply { mkdirs() }
        for (fileName in bundledFiles) {
            val dest = File(outDir, fileName)
            if (dest.exists() && dest.length() > 0L) continue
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

    fun pathFor(context: Context, fileName: String): String {
        val dir = ensureExtracted(context)
        return File(dir, fileName).absolutePath
    }
}
