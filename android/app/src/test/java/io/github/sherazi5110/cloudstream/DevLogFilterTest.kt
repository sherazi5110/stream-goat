package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only the app's own errors start a Sentry report, not the phone's (lines as Sentry received them). */
class DevLogFilterTest {
    @Test fun systemNoiseIsNotReported() {
        listOf(
            "12-16 09:36:36.286 E/VibratorHalWrapper( 1234): Invalid frequency profile received from HAL. resonantFrequencyHz=NaN",
            "12-16 09:36:36.286 E/libc    ( 1234): Access denied finding property \"ro.vendor.sys.NVRM_GPU_DEFAULT_DEVICE_INDEX\"",
            "12-16 09:36:36.286 E/ResourceType( 1234): Invalid resource ID 0x00000000.",
            "12-16 09:36:36.286 E/ExoPlayerImplInternal( 1234): Playback error",
            "12-16 09:36:36.286 E/cr_VariationsSeedLoader( 1234): variations_seed_loader.cc:36",
            "12-16 09:36:36.286 E/stremio ( 1234): https://x/meta.json: kotlinx.coroutines.JobCancellationException: StandaloneCoroutine was cancelled",
            "12-16 09:36:36.286 W/player  ( 1234): a warning only",
        ).forEach { assertFalse(it, DevLog.isAppError(it)) }
    }

    @Test fun appErrorsAreReported() {
        assertTrue(DevLog.isAppError("12-16 09:36:36.286 E/player  ( 1234): ExoPlayer: Source error"))
        assertTrue(DevLog.isAppError("12-16 09:36:36.286 E/AndroidRuntime( 1234): FATAL EXCEPTION: main"))
        assertTrue(DevLog.isAppError("12-16 09:36:36.286 E/Compose ( 1234): \tat io.github.sherazi5110.cloudstream.ui.HomeScreen"))
    }
}
