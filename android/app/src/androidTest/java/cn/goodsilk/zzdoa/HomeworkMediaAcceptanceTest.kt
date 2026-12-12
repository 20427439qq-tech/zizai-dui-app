package cn.goodsilk.zzdoa

import android.net.Uri
import android.test.InstrumentationTestCase
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.RandomAccessFile

class HomeworkMediaAcceptanceTest : InstrumentationTestCase() {
    fun testCompressTheSameSpeechVideosAndReusePreparedBytes(): Unit = runBlocking {
        val context = instrumentation.targetContext
        val fixtures = context.filesDir.resolve("homework-media-fixtures")
        val store = DraftStore(context)
        val large = fixtures.resolve("quiet.mp4").copyTo(fixtures.resolve("large.mp4"), overwrite = true)
        RandomAccessFile(large, "rw").use { file ->
            val atomSize = (HOMEWORK_MAX_BYTES + 1 - file.length()).toInt()
            file.seek(file.length())
            file.writeInt(atomSize)
            file.writeBytes("free")
            file.setLength(HOMEWORK_MAX_BYTES + 1)
        }
        for (name in listOf("quiet.mp4", "noisy.mp4", "cantonese.mov", "large.mp4")) {
            val input = fixtures.resolve(name)
            assertTrue("Missing fixture $name", input.isFile)
            val draft = store.attach("synthetic-media-" + name, "2026-11-15", "video_diary", Uri.fromFile(input))
            try {
                val source = draft.files.single()
                val result = prepareHomeworkMedia(context, source, "video_diary")
                assertTrue("Invalid compressed size for $name", result.bytes in 1..HOMEWORK_MAX_BYTES)
                assertTrue("Size should decrease for $name", result.bytes < source.bytes)
                assertEquals(result, prepareHomeworkMedia(context, source, "video_diary"))
                File(result.path).copyTo(fixtures.resolve("android-" + input.nameWithoutExtension + ".mp4"), overwrite = true)
            } finally {
                store.discard(draft)
            }
        }
        val wave = fixtures.resolve("voice.wav")
        val audio = store.attach("synthetic-media-audio", "2026-11-15", "chant_audio", Uri.fromFile(wave))
        try {
            val result = prepareHomeworkMedia(context, audio.files.single(), "chant_audio")
            assertEquals("audio/mp4", result.mime)
            assertTrue(result.bytes in 1 until wave.length())
            File(result.path).copyTo(fixtures.resolve("android-voice.m4a"), overwrite = true)
        } finally {
            store.discard(audio)
        }
    }
}
