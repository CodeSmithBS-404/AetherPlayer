package com.aether.player

import com.aether.player.core.model.AudioDspPreset
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.BackgroundPlayMode
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.shader.ShaderAssets
import com.aether.player.core.util.SubtitleDiscovery
import com.aether.player.player.AiUpscaleGovernor
import com.aether.player.player.AudioDspBuilder
import com.aether.player.player.BackgroundExitAction
import com.aether.player.player.BackgroundPlayController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V3EngineAndDspTest {

    @Test
    fun allBundledGlslShaders_haveValidMpvHookSyntaxAndBalancedDelimiters() {
        val shaderDir = File("src/main/assets/shaders")
        assertTrue("Shader directory missing: ${shaderDir.absolutePath}", shaderDir.isDirectory)

        for (fileName in ShaderAssets.bundledFiles) {
            val file = File(shaderDir, fileName)
            assertTrue("Missing shader asset: $fileName", file.isFile && file.length() > 100L)
            val src = file.readText()
            assertTrue("$fileName missing //!HOOK", src.contains("//!HOOK "))
            assertTrue("$fileName missing //!BIND", src.contains("//!BIND "))
            assertTrue("$fileName missing //!DESC", src.contains("//!DESC "))
            assertTrue("$fileName missing vec4 hook()", src.contains("vec4 hook()"))

            var braces = 0
            var parens = 0
            for (ch in src) {
                when (ch) {
                    '{' -> braces++
                    '}' -> braces--
                    '(' -> parens++
                    ')' -> parens--
                }
                assertTrue("$fileName has negative brace balance", braces >= 0)
                assertTrue("$fileName has negative paren balance", parens >= 0)
            }
            assertEquals("$fileName has unbalanced braces", 0, braces)
            assertEquals("$fileName has unbalanced parens", 0, parens)
        }
    }

    @Test
    fun audioDspBuilder_buildsValidFiltergraphsWithTrailingLimiter() {
        // Guaranteed clean baseline: STUDIO_PURE with flat EQ and 100% volume emits empty chain
        val pureAf = AudioDspBuilder.buildLavfiChain(
            AudioEqState(enabled = false, dspPreset = AudioDspPreset.STUDIO_PURE),
            boostVolumePercent = 100,
        )
        assertEquals("", pureAf)
        assertTrue(AudioDspBuilder.isValidFilterString(pureAf))

        // Boost > 100% on STUDIO_PURE applies ONLY alimiter
        val boostOnlyAf = AudioDspBuilder.buildLavfiChain(
            AudioEqState(enabled = false, dspPreset = AudioDspPreset.STUDIO_PURE),
            boostVolumePercent = 150,
        )
        assertTrue(AudioDspBuilder.isValidFilterString(boostOnlyAf))
        assertTrue(boostOnlyAf.endsWith("alimiter=level_in=1:level_out=0.95:limit=0.95:attack=5:release=50]"))

        for (preset in AudioDspPreset.entries) {
            val state = AudioEqState(
                enabled = true,
                dspPreset = preset,
                dialogueBoostDb = 3,
                bassBoost = 5,
                soundstageWidth = 4,
                bandsDb = listOf(2, 1, 0, 0, 1, 2, 1, 0, 2, 3),
            )
            val af = AudioDspBuilder.buildLavfiChain(state, boostVolumePercent = 160)
            assertTrue("Invalid filtergraph for $preset: $af", AudioDspBuilder.isValidFilterString(af))
            assertFalse("Uncompiled bs2b must not appear in $preset: $af", af.contains("bs2b", ignoreCase = true))
            assertFalse("Uncompiled soxr must not appear in $preset: $af", af.contains("soxr", ignoreCase = true))
            assertTrue("Limiter must be last in filtergraph for $preset: $af", af.endsWith("alimiter=level_in=1:level_out=0.95:limit=0.95:attack=5:release=50]"))
        }

        // Mono downmix must skip stereo widening/crossfeed
        val monoAf = AudioDspBuilder.buildLavfiChain(
            AudioEqState(dspPreset = AudioDspPreset.CINEMA_SPATIAL, monoDownmix = true, soundstageWidth = 8),
            boostVolumePercent = 100,
        )
        assertTrue(AudioDspBuilder.isValidFilterString(monoAf))
        assertFalse("Mono must not apply bs2b", monoAf.contains("bs2b"))
        assertFalse("Mono must not apply extrastereo", monoAf.contains("extrastereo"))

        // Validator must reject bs2b and soxr explicitly
        assertFalse(AudioDspBuilder.isValidFilterString("lavfi=[bs2b=profile=cmoy]"))
        assertFalse(AudioDspBuilder.isValidFilterString("lavfi=[aresample=resampler=soxr]"))
    }

    @Test
    fun aiUpscaleGovernor_resolvesResolutionTiersAndStepsDownOnDrops() {
        val gov = AiUpscaleGovernor()
        // Both 720p and 1080p get FSR + CAS (AI_CINEMA); 2K gets light CAS; 4K stays native OFF
        assertEquals(UpscalePreset.AI_CINEMA, gov.resolveEffectivePreset(UpscalePreset.AI_AUTO, 1280, 720))
        assertEquals(UpscalePreset.AI_CINEMA, gov.resolveEffectivePreset(UpscalePreset.AI_AUTO, 1920, 1080))
        assertEquals(UpscalePreset.AI_BALANCED_HD, gov.resolveEffectivePreset(UpscalePreset.AI_AUTO, 2560, 1440))
        assertEquals(UpscalePreset.OFF, gov.resolveEffectivePreset(UpscalePreset.AI_AUTO, 3840, 2160))

        // No drops -> no step down
        assertNull(gov.recordFrameDrops(1000L, 0L, UpscalePreset.AI_AUTO, 1280, 720))
        assertNull(gov.recordFrameDrops(2000L, 2L, UpscalePreset.AI_AUTO, 1280, 720))

        // Spike >= 6 drops in 3s window -> step down from AI_CINEMA to AI_BALANCED_HD
        val stepped = gov.recordFrameDrops(3500L, 9L, UpscalePreset.AI_AUTO, 1280, 720)
        assertNotNull(stepped)
        assertEquals(UpscalePreset.AI_BALANCED_HD, stepped)
    }

    @Test
    fun backgroundPlayController_supportsLongPressAutoBgAndManualRules() {
        val c = BackgroundPlayController()
        c.onNewSession(audioOnly = false)
        assertEquals(
            BackgroundExitAction.PAUSE_AND_STOP_SERVICE,
            c.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.ALWAYS),
        )

        // Long-press toggle keeps background play active across home/screen-off
        assertTrue(c.toggleAutoBgForSession())
        assertEquals(
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO,
            c.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.ALWAYS),
        )

        // Returning to foreground preserves autoBgForSession
        c.onReturnToForeground()
        assertTrue(c.autoBgForSession)

        // Explicit stop clears everything
        c.onExplicitStop()
        assertFalse(c.autoBgForSession)
        assertFalse(c.isManualBgPlayArmed)
    }

    @Test
    fun subtitleDiscovery_findsMatchingSubsInSameFolderAndSubsSubfolder() {
        val tempRoot = java.nio.file.Files.createTempDirectory("aether_sub_test").toFile()
        try {
            val video = File(tempRoot, "Inception.2010.1080p.mkv").apply { writeText("v") }
            File(tempRoot, "Inception.2010.1080p.srt").apply { writeText("sub1") }
            val subsDir = File(tempRoot, "Subs").apply { mkdirs() }
            File(subsDir, "Inception.2010.1080p_en.ass").apply { writeText("sub2") }
            File(tempRoot, "Unrelated.srt").apply { writeText("nope") }

            val found = SubtitleDiscovery.discoverForVideo(video.absolutePath)
            assertTrue(found.size >= 3)
            assertEquals("Inception.2010.1080p.srt", found[0].displayName)
            assertEquals("Same Folder", found[0].sourceLabel)
            assertEquals("Subs/", found[1].sourceLabel)
            assertEquals("Unrelated.srt", found[2].displayName)
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
