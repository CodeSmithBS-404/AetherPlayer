package com.aether.player.core.shader

import android.content.Context
import com.aether.player.core.model.UpscaleStrength
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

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

    /**
     * Generates strength-tuned variants for [CAS] and [FSR] so Balanced / Sharp / Ultra
     * adjustments directly update GPU shader sharpness in `libmpv`'s shader cache.
     */
    fun chainForWithStrength(
        context: Context,
        strength: UpscaleStrength,
        vararg fileNames: String,
    ): String {
        val dir = ensureExtracted(context)
        val suffix = strength.name.lowercase(Locale.US)
        return fileNames
            .mapNotNull { fileName ->
                val resolvedFile = when (fileName) {
                    CAS -> materializeTunedShader(
                        dir = dir,
                        baseName = CAS,
                        outName = "CAS_$suffix.glsl",
                        defineName = "SHARPNESS",
                        value = strength.casSharpness,
                    )
                    FSR -> materializeTunedShader(
                        dir = dir,
                        baseName = FSR,
                        outName = "FSR_$suffix.glsl",
                        defineName = "FSR_SHARPNESS",
                        value = strength.fsrSharpness,
                    )
                    else -> File(dir, fileName)
                }
                resolvedFile.takeIf { it.isFile && it.length() > 0L }
            }
            .joinToString(":") { it.absolutePath }
    }

    private fun materializeTunedShader(
        dir: File,
        baseName: String,
        outName: String,
        defineName: String,
        value: Float,
    ): File {
        val base = File(dir, baseName)
        if (!base.isFile) return base
        val out = File(dir, outName)
        val formatted = String.format(Locale.US, "%.2f", value.coerceIn(0.1f, 1.0f))
        val targetLine = "#define $defineName $formatted"
        val regex = Regex("""#define\s+$defineName\s+[0-9.]+""")
        val tuned = runCatching {
            val src = base.readText()
            if (regex.containsMatchIn(src)) src.replace(regex, targetLine) else src
        }.getOrNull() ?: return base
        val bytes = tuned.toByteArray()
        if (!out.isFile || out.length() != bytes.size.toLong() || runCatching { out.readText() }.getOrNull() != tuned) {
            runCatching { FileOutputStream(out).use { it.write(bytes) } }
        }
        return out
    }
}
