package com.omnihealth.app

import android.content.Context
import com.k2fsa.sherpa.onnx.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Audio is decoded and recognized inside the app. Only reviewed text enters AiApi.
internal object OfflineSpeech {
    private val lock=Mutex()
    suspend fun transcribe(context:Context,file:File):String=withContext(Dispatchers.Default) {
        lock.withLock {
            val pcm=withTimeout(15000) { decodeMemo(file) }
            if(pcm.size<3200 || pcm.none { kotlin.math.abs(it)>.003f }) throw AiIssue("没有听清，请重新录音")
            ensureActive()
            val config=OfflineRecognizerConfig(modelConfig=OfflineModelConfig(
                paraformer=OfflineParaformerModelConfig(model="paraformer/model.int8.onnx"),
                tokens="paraformer/tokens.txt",numThreads=2,provider="cpu"))
            val recognizer=OfflineRecognizer(context.assets,config)
            try {
                val stream=recognizer.createStream()
                try {
                    stream.acceptWaveform(pcm,16000)
                    ensureActive()
                    recognizer.decode(stream)
                    recognizer.getResult(stream).text.trim().takeIf { it.isNotBlank() }
                        ?: throw AiIssue("没有听清，请重新录音")
                } finally { stream.release() }
            } finally { recognizer.release() }
        }
    }
    suspend fun demo(context:Context):String=withContext(Dispatchers.IO) {
        val file=File.createTempFile("demo-",".m4a",context.cacheDir)
        try {
            context.assets.open("speech-demo.m4a").use { input -> file.outputStream().use { input.copyTo(it) } }
            transcribe(context,file)
        } finally { file.delete() }
    }
}
