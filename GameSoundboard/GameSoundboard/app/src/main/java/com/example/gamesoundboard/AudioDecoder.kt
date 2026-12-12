package com.example.gamesoundboard

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.nio.ByteOrder

/** Decodes any audio file (mp3, wav, m4a, ogg...) to mono 16-bit PCM. Max 10 minutes. */
object AudioDecoder {
    class Result(val pcm: ShortArray, val sampleRate: Int)

    private const val MAX_SECONDS = 600

    fun decode(ctx: Context, uri: Uri): Result? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            var track = -1
            for (i in 0 until ex.trackCount) {
                if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; break }
            }
            if (track < 0) return null
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0)
            codec.start()

            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var isFloat = false
            var out = ShortArray(rate * 30)
            var n = 0
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var idle = 0

            while (!outDone && idle < 500) {
                var progressed = false
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                        progressed = true
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    o >= 0 -> {
                        progressed = true
                        val bb = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        bb.position(info.offset); bb.limit(info.offset + info.size)
                        val bytes = if (isFloat) 4 else 2
                        val frames = info.size / (bytes * ch)
                        if (n + frames > out.size) out = out.copyOf(maxOf(out.size * 2, n + frames))
                        if (isFloat) {
                            val fb = bb.asFloatBuffer()
                            for (f in 0 until frames) {
                                var s = 0f
                                for (c in 0 until ch) s += fb.get()
                                out[n++] = (s / ch * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
                            }
                        } else {
                            val sb = bb.asShortBuffer()
                            for (f in 0 until frames) {
                                var s = 0
                                for (c in 0 until ch) s += sb.get()
                                out[n++] = (s / ch).toShort()
                            }
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                        if (n >= rate * MAX_SECONDS) outDone = true
                    }
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val nf = codec.outputFormat
                        rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        isFloat = Build.VERSION.SDK_INT >= 24 &&
                            nf.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            nf.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        progressed = true
                    }
                }
                idle = if (progressed) 0 else idle + 1
            }
            return if (n == 0) null else Result(out.copyOf(n), rate)
        } finally {
            try { codec?.stop() } catch (e: Exception) {}
            try { codec?.release() } catch (e: Exception) {}
            ex.release()
        }
    }
}
