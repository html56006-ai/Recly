package com.rec.app

import android.content.ContentValues
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VideoStudioActivity : AppCompatActivity() {

    private lateinit var videoView: VideoView
    private lateinit var btnPlayPause: Button
    private lateinit var tvSelectedRange: TextView
    private lateinit var tvDurationBadge: TextView
    private lateinit var seekStart: SeekBar
    private lateinit var seekEnd: SeekBar

    private var videoUri: Uri? = null
    private var totalDurationMs = 10_000L
    private var startMs = 0L
    private var endMs = 10_000L
    private var isSaving = false

    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressRunnable = object : Runnable {
        override fun run() {
            if (videoView.isPlaying) {
                val pos = videoView.currentPosition.toLong()
                if (pos >= endMs) {
                    videoView.seekTo(startMs.toInt())
                }
            }
            progressHandler.postDelayed(this, 200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val uriStr = intent.getStringExtra("video_uri")
        if (uriStr.isNullOrEmpty()) {
            finish()
            return
        }
        videoUri = Uri.parse(uriStr)

        val blue = ContextCompat.getColor(this, R.color.rec_blue)
        val pink = ContextCompat.getColor(this, R.color.rec_pink)
        val softBlue = ContextCompat.getColor(this, R.color.rec_blue_soft)
        val ashWhite = ContextCompat.getColor(this, R.color.ash_white)
        val cardWhite = ContextCompat.getColor(this, R.color.card_white)
        val textDark = ContextCompat.getColor(this, R.color.text_dark)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ashWhite)
        }

        // Top Bar (Clean Samsung Gallery style)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(cardWhite)
            setPadding(24, 24, 24, 24)
        }

        val btnBack = Button(this).apply {
            text = "Cancel"
            isAllCaps = false
            textSize = 13f
            setBackgroundColor(Color.TRANSPARENT)
            setTextColor(textDark)
            setOnClickListener { finish() }
        }

        val tvTitle = TextView(this).apply {
            text = "Trim Video"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(textDark)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnSave = Button(this).apply {
            text = "Save"
            isAllCaps = false
            textSize = 13f
            setTextColor(blue)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { exportTrim(cutMiddle = false) }
        }

        topBar.addView(btnBack)
        topBar.addView(tvTitle)
        topBar.addView(btnSave)
        root.addView(topBar)

        // Video Preview Area
        val previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0F172A"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        videoView = VideoView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        previewBox.addView(videoView)
        root.addView(previewBox)

        // Bottom Timeline & Controls Panel
        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cardWhite)
            setPadding(28, 22, 28, 28)
        }

        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        btnPlayPause = Button(this).apply {
            text = "Pause"
            isAllCaps = false
            textSize = 12f
            backgroundTintList = android.content.res.ColorStateList.valueOf(softBlue)
            setTextColor(blue)
            setOnClickListener { togglePlayback() }
        }

        tvSelectedRange = TextView(this).apply {
            text = "00:00.0  -  00:10.0"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(textDark)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        tvDurationBadge = TextView(this).apply {
            text = "Clip: 10.0s"
            textSize = 12f
            setTextColor(Color.parseColor("#64748B"))
        }

        infoRow.addView(btnPlayPause)
        infoRow.addView(tvSelectedRange)
        infoRow.addView(tvDurationBadge)
        bottomPanel.addView(infoRow)

        // Timeline Card
        val timelineCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 18)
            background = GradientDrawable().apply {
                setColor(ashWhite)
                cornerRadius = 24f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 16
                bottomMargin = 16
            }
        }

        val lblIn = TextView(this).apply {
            text = "In Point (Drag to trim start)"
            textSize = 12f
            setTextColor(blue)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        seekStart = SeekBar(this).apply {
            max = 1000
            progress = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6; bottomMargin = 14 }
        }

        val lblOut = TextView(this).apply {
            text = "Out Point (Drag to trim end)"
            textSize = 12f
            setTextColor(pink)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        seekEnd = SeekBar(this).apply {
            max = 1000
            progress = 1000
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6 }
        }

        timelineCard.addView(lblIn)
        timelineCard.addView(seekStart)
        timelineCard.addView(lblOut)
        timelineCard.addView(seekEnd)
        bottomPanel.addView(timelineCard)

        // Simple Cut Mode Buttons
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val btnKeep = Button(this).apply {
            text = "Save Trimmed Clip"
            isAllCaps = false
            textSize = 13f
            backgroundTintList = android.content.res.ColorStateList.valueOf(blue)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, 118, 1f).apply { rightMargin = 10 }
            setOnClickListener { exportTrim(cutMiddle = false) }
        }

        val btnCutOut = Button(this).apply {
            text = "Cut Out Selection"
            isAllCaps = false
            textSize = 13f
            backgroundTintList = android.content.res.ColorStateList.valueOf(pink)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, 118, 1f).apply { leftMargin = 10 }
            setOnClickListener { exportTrim(cutMiddle = true) }
        }

        actionRow.addView(btnKeep)
        actionRow.addView(btnCutOut)
        bottomPanel.addView(actionRow)

        root.addView(bottomPanel)
        setContentView(root)

        initPlayerAndSliders()
    }

    override fun onResume() {
        super.onResume()
        progressHandler.post(progressRunnable)
    }

    override fun onPause() {
        super.onPause()
        progressHandler.removeCallbacks(progressRunnable)
        if (videoView.isPlaying) {
            videoView.pause()
        }
    }

    private fun togglePlayback() {
        if (videoView.isPlaying) {
            videoView.pause()
            btnPlayPause.text = "Play"
        } else {
            if (videoView.currentPosition < startMs.toInt() || videoView.currentPosition >= endMs.toInt()) {
                videoView.seekTo(startMs.toInt())
            }
            videoView.start()
            btnPlayPause.text = "Pause"
        }
    }

    private fun initPlayerAndSliders() {
        val uri = videoUri ?: return
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(this, uri)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            totalDurationMs = (dur ?: 10_000L).coerceAtLeast(1000L)
            retriever.release()
        } catch (_: Exception) {
        }

        startMs = 0L
        endMs = totalDurationMs
        refreshLabels()

        videoView.setVideoURI(uri)
        videoView.setOnPreparedListener { mp ->
            mp.isLooping = false
            videoView.start()
            btnPlayPause.text = "Pause"
        }

        seekStart.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val target = (totalDurationMs * progress) / 1000L
                startMs = target.coerceAtMost((endMs - 400L).coerceAtLeast(0L))
                videoView.seekTo(startMs.toInt())
                refreshLabels()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {
                videoView.pause()
                btnPlayPause.text = "Play"
            }
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        seekEnd.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val target = (totalDurationMs * progress) / 1000L
                endMs = target.coerceAtLeast((startMs + 400L).coerceAtMost(totalDurationMs))
                videoView.seekTo(endMs.toInt())
                refreshLabels()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {
                videoView.pause()
                btnPlayPause.text = "Play"
            }
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun formatTime(ms: Long): String {
        val totalSec = ms / 1000.0
        val mins = (totalSec / 60).toInt()
        val secs = totalSec % 60
        return String.format(Locale.US, "%02d:%04.1f", mins, secs)
    }

    private fun refreshLabels() {
        tvSelectedRange.text = "${formatTime(startMs)}  -  ${formatTime(endMs)}"
        val activeLenSec = if (endMs > startMs) (endMs - startMs) / 1000.0 else 0.0
        tvDurationBadge.text = String.format(Locale.US, "Sel: %.1fs", activeLenSec)
    }

    private fun exportTrim(cutMiddle: Boolean) {
        if (isSaving) return
        val srcUri = videoUri ?: return
        isSaving = true
        Toast.makeText(this, "Saving video...", Toast.LENGTH_SHORT).show()

        Thread {
            val inFile = copyUriToCache(srcUri, "trim_src.mp4")
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outName = if (cutMiddle) "REC_CUT_$stamp.mp4" else "REC_TRIM_$stamp.mp4"
            val outFile = File(cacheDir, outName)

            val ok = if (inFile != null) {
                muxTrimmed(inFile, outFile, startMs * 1000L, endMs * 1000L, cutMiddle)
            } else {
                false
            }

            if (ok) {
                saveToMoviesRec(outFile, outName)
            }

            inFile?.delete()
            outFile.delete()

            runOnUiThread {
                isSaving = false
                if (ok) {
                    Toast.makeText(this, "Saved $outName to Movies/Rec", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    Toast.makeText(this, "Could not trim this clip", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun muxTrimmed(
        inFile: File,
        outFile: File,
        startUs: Long,
        endUs: Long,
        cutMiddle: Boolean
    ): Boolean {
        return try {
            val extractor = MediaExtractor().apply { setDataSource(inFile.absolutePath) }
            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackMap = HashMap<Int, Int>()

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    trackMap[i] = muxer.addTrack(format)
                    extractor.selectTrack(i)
                }
            }
            muxer.start()

            if (!cutMiddle) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            val buffer = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()
            val gapUs = (endUs - startUs).coerceAtLeast(0L)

            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val pts = extractor.sampleTime
                if (!cutMiddle && pts > endUs) break

                val keep = if (!cutMiddle) pts >= startUs else (pts < startUs || pts > endUs)
                if (keep) {
                    val dst = trackMap[extractor.sampleTrackIndex]
                    if (dst != null) {
                        val adjPts = if (!cutMiddle) {
                            (pts - startUs).coerceAtLeast(0L)
                        } else {
                            if (pts < startUs) pts else (pts - gapUs).coerceAtLeast(0L)
                        }
                        info.set(
                            0,
                            size,
                            adjPts,
                            if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else {
                                0
                            }
                        )
                        muxer.writeSampleData(dst, buffer, info)
                    }
                }
                extractor.advance()
            }

            extractor.release()
            muxer.stop()
            muxer.release()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun copyUriToCache(uri: Uri, name: String): File? {
        return try {
            val f = File(cacheDir, name)
            contentResolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(f).use { out -> inp.copyTo(out) }
            }
            f
        } catch (_: Exception) {
            null
        }
    }

    private fun saveToMoviesRec(src: File, displayName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Rec")
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                }
            }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Rec")
            if (!dir.exists()) dir.mkdirs()
            src.copyTo(File(dir, displayName), overwrite = true)
        }
    }
}
