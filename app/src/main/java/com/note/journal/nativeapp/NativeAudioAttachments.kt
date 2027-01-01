package com.note.journal.nativeapp

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

object NativeAudioAttachments {
    private const val MAX_AUDIO_ITEMS = 4
    private const val MAX_FILE_BYTES = 4_200_000L
    private const val MAX_DATA_CHARS = 5_800_000

    fun createRecorder(context: Context, file: File): MediaRecorder {
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        recorder.setAudioSamplingRate(44100)
        recorder.setAudioEncodingBitRate(96000)
        recorder.setOutputFile(file.absolutePath)
        recorder.prepare()
        recorder.start()
        return recorder
    }

    suspend fun encodeRecording(file: File): String = withContext(Dispatchers.IO) {
        require(file.exists() && file.length() in 1..MAX_FILE_BYTES) {
            "حجم التسجيل أكبر من الحد المسموح أو أن التسجيل فارغ."
        }
        val bytes = FileInputStream(file).use { it.readBytes() }
        val dataUrl = "data:audio/mp4;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        require(dataUrl.length <= MAX_DATA_CHARS) { "حجم التسجيل أكبر من الحد المسموح." }
        dataUrl
    }

    fun parse(raw: String): List<String> = runCatching {
        val array = org.json.JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optString(index)
                if (item.startsWith("data:audio/") && item.length <= MAX_DATA_CHARS) add(item)
            }
        }.take(MAX_AUDIO_ITEMS)
    }.getOrDefault(emptyList())

    fun encode(items: List<String>): String =
        org.json.JSONArray().apply {
            items.take(MAX_AUDIO_ITEMS).forEach { value ->
                if (value.startsWith("data:audio/") && value.length <= MAX_DATA_CHARS) put(value)
            }
        }.toString()
}
