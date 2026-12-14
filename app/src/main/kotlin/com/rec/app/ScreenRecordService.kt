package com.rec.app

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScreenRecordService : Service() {

    companion object {
        const val ACTION_START = "com.rec.app.ACTION_START"
        const val ACTION_STOP = "com.rec.app.ACTION_STOP"
        const val ACTION_SCREENSHOT = "com.rec.app.ACTION_SCREENSHOT"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"
        const val EXTRA_AUDIO_MODE = "audio_mode" // 0 = Voiceover (Mic), 1 = Device, 2 = Both
        const val CHANNEL_ID = "rec_screen_channel"
        const val NOTIF_ID = 1001
        var isRecording = false
    }

    private var mediaProjection: MediaProjection? = null
    private var mediaRecorder: MediaRecorder? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var imageVirtualDisplay: VirtualDisplay? = null
    private var outputPfd: ParcelFileDescriptor? = null
    private var tempFile: File? = null
    private var finalFileName: String = ""

    private var audioMode = 0
    private var audioRecord: AudioRecord? = null
    private var audioThread: Thread? = null
    @Volatile
    private var isCapturingInternalAudio = false

    private var screenWidth = 720
    private var screenHeight = 1280
    private var screenDensity = 320

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                audioMode = intent.getIntExtra(EXTRA_AUDIO_MODE, 0)
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (resultCode == Activity.RESULT_OK && data != null) {
                    createNotificationChannel()
                    startForeground(NOTIF_ID, buildNotification())
                    startRecording(resultCode, data)
                } else {
                    stopSelf()
                }
            }
            ACTION_SCREENSHOT -> captureScreenshot()
            ACTION_STOP -> {
                stopRecording()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRecording(resultCode: Int, data: Intent) {
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            screenWidth = ((metrics.widthPixels / 2) * 2).coerceAtMost(1080)
            screenHeight = ((metrics.heightPixels / 2) * 2).coerceAtMost(1920)
            screenDensity = metrics.densityDpi

            val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = mpManager.getMediaProjection(resultCode, data)

            mediaProjection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopRecording()
                }
            }, Handler(Looper.getMainLooper()))

            setupMediaRecorder()

            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "RecScreenDisplay",
                screenWidth,
                screenHeight,
                screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mediaRecorder?.surface,
                null,
                null
            )

            mediaRecorder?.start()
            isRecording = true

            if ((audioMode == 1 || audioMode == 2) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startInternalAudioCapture()
            }

            sendBroadcast(Intent("com.rec.app.STATE_CHANGED"))
            val modeLabel = when (audioMode) {
                1 -> "Device audio"
                2 -> "Voiceover + Device audio"
                else -> "Voiceover (Mic)"
            }
            Toast.makeText(this, "Recording ($modeLabel)", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Recording error: ${e.message}", Toast.LENGTH_LONG).show()
            stopRecording()
            stopSelf()
        }
    }

    private fun setupMediaRecorder() {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        finalFileName = "REC_$timestamp.mp4"
        tempFile = File(cacheDir, finalFileName)

        mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        val useMicDirect = (audioMode == 0 || audioMode == 2)

        mediaRecorder?.apply {
            if (useMicDirect) {
                setAudioSource(MediaRecorder.AudioSource.MIC)
            }
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(tempFile?.absolutePath)
            setVideoSize(screenWidth, screenHeight)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (useMicDirect) {
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            }
            setVideoEncodingBitRate(5_000_000)
            setVideoFrameRate(30)
            prepare()
        }
    }

    private fun startInternalAudioCapture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val projection = mediaProjection ?: return
        try {
            val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(44100)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(44100, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            @Suppress("MissingPermission")
            val recorder = AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBuf * 2)
                .setAudioPlaybackCaptureConfig(config)
                .build()

            audioRecord = recorder
            isCapturingInternalAudio = true
            val pcmFile = File(cacheDir, "internal_audio.pcm")
            recorder.startRecording()

            audioThread = Thread {
                FileOutputStream(pcmFile).use { fos ->
                    val buffer = ByteArray(minBuf)
                    while (isCapturingInternalAudio) {
                        val read = recorder.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            fos.write(buffer, 0, read)
                        }
                    }
                }
            }.apply { start() }
        } catch (_: Exception) {
            isCapturingInternalAudio = false
        }
    }

    private fun stopInternalAudioCapture() {
        isCapturingInternalAudio = false
        try {
            audioThread?.join(500)
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioThread = null
        audioRecord = null
    }

    private fun saveTempVideoToGallery() {
        val src = tempFile ?: return
        if (!src.exists() || src.length() == 0L) return

        val pcmFile = File(cacheDir, "internal_audio.pcm")
        val finalSource = if (pcmFile.exists() && pcmFile.length() > 0L) {
            muxPcmIntoMp4(src, pcmFile) ?: src
        } else {
            src
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, finalFileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Rec")
                }
                val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                outputPfd = uri?.let { contentResolver.openFileDescriptor(it, "w") }
                outputPfd?.fileDescriptor?.let { fd ->
                    FileOutputStream(fd).use { out ->
                        finalSource.inputStream().use { input -> input.copyTo(out) }
                    }
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "Rec"
                )
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, finalFileName)
                finalSource.copyTo(outFile, overwrite = true)
            }
        } catch (_: Exception) {
        } finally {
            try {
                outputPfd?.close()
                src.delete()
                pcmFile.delete()
                if (finalSource != src) finalSource.delete()
            } catch (_: Exception) {
            }
            outputPfd = null
            tempFile = null
        }
    }

    private fun muxPcmIntoMp4(videoFile: File, pcmFile: File): File? {
        return try {
            val outFile = File(cacheDir, "muxed_$finalFileName")
            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val extractor = android.media.MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
            var videoTrackIndex = -1
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    videoTrackIndex = muxer.addTrack(fmt)
                    extractor.selectTrack(i)
                    break
                }
            }

            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            val muxerAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val buf = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            if (videoTrackIndex >= 0) {
                while (true) {
                    val sampleSize = extractor.readSampleData(buf, 0)
                    if (sampleSize < 0) break
                    info.set(0, sampleSize, extractor.sampleTime, if ((extractor.sampleFlags and android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(videoTrackIndex, buf, info)
                    extractor.advance()
                }
            }
            extractor.release()

            val pcmBytes = pcmFile.readBytes()
            var offset = 0
            var ptsUs = 0L
            val chunkSize = 4096
            while (offset < pcmBytes.size) {
                val inIdx = encoder.dequeueInputBuffer(5000)
                if (inIdx >= 0) {
                    val inBuf = encoder.getInputBuffer(inIdx) ?: continue
                    inBuf.clear()
                    val len = minOf(chunkSize, pcmBytes.size - offset)
                    inBuf.put(pcmBytes, offset, len)
                    encoder.queueInputBuffer(inIdx, 0, len, ptsUs, 0)
                    ptsUs += (len * 1_000_000L) / (44100 * 2)
                    offset += len
                }
                drainEncoder(encoder, muxer, muxerAudioTrack, info, false)
            }
            val eosIdx = encoder.dequeueInputBuffer(5000)
            if (eosIdx >= 0) {
                encoder.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainEncoder(encoder, muxer, muxerAudioTrack, info, true)

            encoder.stop()
            encoder.release()
            muxer.stop()
            muxer.release()
            outFile
        } catch (_: Exception) {
            null
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        track: Int,
        info: MediaCodec.BufferInfo,
        endOfStream: Boolean
    ) {
        while (true) {
            val outIdx = encoder.dequeueOutputBuffer(info, 2000)
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break
            } else if (outIdx >= 0) {
                val outBuf = encoder.getOutputBuffer(outIdx) ?: continue
                if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    muxer.writeSampleData(track, outBuf, info)
                }
                encoder.releaseOutputBuffer(outIdx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
    }

    private fun captureScreenshot() {
        val projection = mediaProjection ?: return
        try {
            imageReader?.close()
            imageVirtualDisplay?.release()

            imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
            imageVirtualDisplay = projection.createVirtualDisplay(
                "RecScreenshotDisplay",
                screenWidth,
                screenHeight,
                screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                null
            )

            Handler(Looper.getMainLooper()).postDelayed({
                val image = imageReader?.acquireLatestImage()
                if (image != null) {
                    val planes = image.planes
                    val buffer = planes[0].buffer
                    val pixelStride = planes[0].pixelStride
                    val rowStride = planes[0].rowStride
                    val rowPadding = rowStride - pixelStride * screenWidth

                    val bitmap = Bitmap.createBitmap(
                        screenWidth + rowPadding / pixelStride,
                        screenHeight,
                        Bitmap.Config.ARGB_8888
                    )
                    bitmap.copyPixelsFromBuffer(buffer)
                    image.close()

                    val cropped = Bitmap.createBitmap(bitmap, 0, 0, screenWidth, screenHeight)
                    saveBitmapToGallery(cropped)
                }
                imageVirtualDisplay?.release()
                imageReader?.close()
            }, 250)
        } catch (_: Exception) {
            Toast.makeText(this, "Screenshot failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveBitmapToGallery(bitmap: Bitmap) {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "SHOT_$timestamp.png"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Rec")
            }
        }

        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            sendBroadcast(Intent("com.rec.app.STATE_CHANGED"))
            Toast.makeText(this, "Screenshot saved!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopRecording() {
        if (!isRecording) return
        isRecording = false
        stopInternalAudioCapture()
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaRecorder?.reset()
            mediaRecorder?.release()
            virtualDisplay?.release()
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaRecorder = null
        virtualDisplay = null
        mediaProjection = null

        saveTempVideoToGallery()
        sendBroadcast(Intent("com.rec.app.STATE_CHANGED"))
        Toast.makeText(this, "Video saved to Movies/Rec", Toast.LENGTH_SHORT).show()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Recly Screen Recorder",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, ScreenRecordService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val shotIntent = Intent(this, ScreenRecordService::class.java).apply {
            action = ACTION_SCREENSHOT
        }
        val shotPending = PendingIntent.getService(
            this, 2, shotIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Recly is recording your screen")
            .setContentText("Tap Screenshot or Stop below")
            .setSmallIcon(R.drawable.ic_recly_logo)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_camera, "Screenshot", shotPending)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPending)
            .build()
    }
}
