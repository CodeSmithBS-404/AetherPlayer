package com.aether.player.core.shader

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * Extracts bundled OpenGL ES / `libplacebo`-compatible GLSL upscaling & chroma
 * restoration shaders from `assets/shaders/` into `filesDir/shaders/` once so
 * `libmpv` compiles them into the persistent GPU shader cache in <5 ms on subsequent launches.
 */
object ShaderAssets {

    private const val ASSET_DIR = "shaders"

    const val CAS = "CAS.glsl"
    const val FSR = "FSR.glsl"
    const val KRIG_BILATERAL = "KrigBilateral.glsl"
    const val FSRCNNX = "FSRCNNX_x2_8-0-4-1.glsl"
    const val ANIME_RESTORE = "Anime4K_Restore_CNN_S.glsl"
    const val ANIME_UPSCALE = "Anime4K_Upscale_CNN_x2_S.glsl"

    val bundledFiles: List<String> = listOf(
        CAS,
        FSR,
        KRIG_BILATERAL,
        FSRCNNX,
        ANIME_RESTORE,
        ANIME_UPSCALE,
    )

    fun ensureExtracted(context: Context): File {
        val outDir = File(context.filesDir, "shaders").apply { mkdirs() }
        for (fileName in bundledFiles) {
            val dest = File(outDir, fileName)
            runCatching {
                val assetBytes = context.assets.open("$ASSET_DIR/$fileName").use { it.readBytes() }
                if (!dest.isFile || dest.length() != assetBytes.size.toLong()) {
                    FileOutputStream(dest).use { output -> output.write(assetBytes) }
                }
            }
        }
        return outDir
    }

    fun pathFor(context: Context, fileName: String): String {
        val dir = ensureExtracted(context)
        return File(dir, fileName).absolutePath
    }

    fun chainFor(context: Context, vararg fileNames: String): String {
        val dir = ensureExtracted(context)
        return fileNames
            .map { File(dir, it) }
            .filter { it.isFile && it.length() > 0L }
            .joinToString(":") { it.absolutePath }
    }
}
