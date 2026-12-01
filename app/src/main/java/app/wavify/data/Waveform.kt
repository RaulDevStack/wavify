package app.wavify.data

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import java.io.File
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Forma de onda de una canción: se decodifica el audio entero UNA vez (con el decodificador
 * del propio Android, sin librerías) y se resume en [BINS] valores de 0 a 255 (la barra luego los interpola al ancho que tenga).
 * Tarda 1-3 s por canción; se hace en segundo plano justo después de descargarla.
 */
object Waveform {
    const val BINS = 240 // suficientes para que la barra se vea detallada en cualquier pantalla

    fun compute(file: File): List<Int>? = runCatching { decode(file) }
        .onFailure { Log.w("Waveform", "No se pudo calcular la onda de ${file.name}", it) }
        .getOrNull()

    private fun decode(file: File): List<Int>? {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.path)
        val trackIndex = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return null.also { extractor.release() }
        extractor.selectTrack(trackIndex)
        val format = extractor.getTrackFormat(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        if (durationUs <= 0) return null.also { extractor.release() }

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val sums = DoubleArray(BINS)
        val counts = IntArray(BINS)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                if (outIndex >= 0) {
                    if (info.size > 0) {
                        val out = codec.getOutputBuffer(outIndex)!!
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        val pcm = out.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val bin = ((info.presentationTimeUs.toDouble() / durationUs) * BINS).toInt().coerceIn(0, BINS - 1)
                        // Muestreamos 1 de cada 16 valores: sobra para la forma general y es 16x más rápido
                        var i = 0
                        while (i < pcm.limit()) {
                            val v = pcm.get(i) / 32768.0
                            sums[bin] += v * v
                            counts[bin]++
                            i += 16
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            extractor.release()
        }

        val rms = DoubleArray(BINS) { if (counts[it] > 0) sqrt(sums[it] / counts[it]) else 0.0 }
        val peak = max(rms.maxOrNull() ?: 0.0, 1e-6)
        // Curva suave (^0.8) para que las partes tranquilas no queden planas
        return rms.map { ((it / peak).pow(0.8) * 255).toInt().coerceIn(6, 255) }
    }
}
