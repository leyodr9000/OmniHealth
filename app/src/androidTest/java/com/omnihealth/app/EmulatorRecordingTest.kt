package com.omnihealth.app

import org.junit.Test
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.junit4.createComposeRule

class EmulatorRecordingTest {
    @get:org.junit.Rule val activity=createComposeRule()
    @Test fun m4a() {
        org.junit.Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val mic=VoiceMemo(ctx)
        mic.start()
        Thread.sleep(1400)
        val file=checkNotNull(mic.stop())
        try {
            check(file.length()>100)
            val meta=android.media.MediaMetadataRetriever()
            try {
                meta.setDataSource(file.absolutePath)
                check(meta.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()>300L)
            } finally { meta.release() }
        } finally { file.delete() }
    }
}
