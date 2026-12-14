package com.rec.app

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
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
    private lateinit var tvRangeInfo: TextView
    private lateinit var seekStart: SeekBar
    private lateinit var seekEnd: SeekBar
    private lateinit var tvMusicInfo: TextView

    private var videoUri: Uri? = null
    private var musicUri: Uri? = null
    private var totalDurationMs = 10_000L
    private var startMs = 0L
    private var endMs = 10_000L
    private var muteOriginal = false

    private val musicPicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data?.data != null) {
            musicUri = res.data?.data
            tvMusicInfo.text = "Background Music: Selected (will replace/mix audio)"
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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@VideoStudioActivity, R.color.ash_white))
            setPadding(32, 32, 32, 32)
        }

        val header = TextView(this).apply {
            text = "Touch Video Studio"
            textSize = 20f
            setTextColor(ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_blue))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        root.addView(header)

        videoView = VideoView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                560
            ).apply {
                topMargin = 20
                bottomMargin = 16
            }
        }
        root.addView(videoView)

        tvRangeInfo = TextView(this).apply {
            text = "Start: 0.0s   |   End: 10.0s"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@VideoStudioActivity, R.color.text_dark))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        root.addView(tvRangeInfo)

        val lblStart = TextView(this).apply {
            text = "Slide Start Point (Trim Front)"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_blue))
            setPadding(0, 16, 0, 4)
        }
        root.addView(lblStart)

        seekStart = SeekBar(this).apply { max = 1000 }
        root.addView(seekStart)

        val lblEnd = TextView(this).apply {
            text = "Slide End Point (Trim Back)"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_pink))
            setPadding(0, 16, 0, 4)
        }
        root.addView(lblEnd)

        seekEnd = SeekBar(this).apply {
            max = 1000
            progress = 1000
        }
        root.addView(seekEnd)

        // Music & Audio row
        tvMusicInfo = TextView(this).apply {
            text = "Audio: Original Video Sound"
            textSize = 12f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(0, 20, 0, 8)
        }
        root.addView(tvMusicInfo)

        val audioBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val btnAddMusic = Button(this).apply {
            text = "Add Music"
            isAllCaps = false
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_blue_soft)
            )
            setTextColor(ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_blue))
            layoutParams = LinearLayout.LayoutParams(0, 110, 1f).apply { rightMargin = 10 }
            setOnClickListener {
                val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "audio/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                musicPicker.launch(Intent.createChooser(i, "Pick Background Music"))
            }
        }

        val btnMuteToggle = Button(this).apply {
            text = "Mute Original: OFF"
            isAllCaps = false
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_blue_soft)
            )
            setTextColor(ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_blue))
            layoutParams = LinearLayout.LayoutParams(0, 110, 1f).apply { leftMargin = 10 }
            setOnClickListener {
                muteOriginal = !muteOriginal
                text = if (muteOriginal) "Mute Original: ON" else "Mute Original: OFF"
                tvMusicInfo.text = if (muteOriginal) "Audio: Muted" else "Audio: Original Video Sound"
            }
        }
        audioBtnRow.addView(btnAddMusic)
        audioBtnRow.addView(btnMuteToggle)
        root.addView(audioBtnRow)

        // Action Buttons: Keep Selected (Front/Back Trim) & Cut Middle Out
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 24, 0, 0)
        }

        val btnKeepRange = Button(this).apply {
            text = "Save Trimmed"
            isAllCaps = false
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_blue)
            )
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, 125, 1f).apply { rightMargin = 10 }
            setOnClickListener { exportEditedVideo(cutMiddle = false) }
        }

        val btnCutMiddle = Button(this).apply {
            text = "Cut Center Out"
            isAllCaps = false
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@VideoStudioActivity, R.color.rec_pink)
            )
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, 125, 1f).apply { leftMargin = 10 }
            setOnClickListener { exportEditedVideo(cutMiddle = true) }
        }
        actionRow.addView(btnKeepRange)
        actionRow.addView(btnCutMiddle)
        root.addView(actionRow)

        setContentView(root)
        setupVideoPreview()
    }

    private fun setupVideoPreview() {
        val uri = videoUri ?: return
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(this, uri)
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            totalDurationMs = (durStr?.toLongOrNull() ?: 10_000L).coerceAtLeast(1000L)
            retriever.release()
        } catch (_: Exception) {
        }

        startMs = 0L
        endMs = totalDurationMs
        updateRangeLabel()

        videoView.setVideoURI(uri)
        videoView.setOnPreparedListener { mp ->
            mp.isLooping = true
            videoView.start()
        }

        seekStart.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val candidate = (totalDurationMs * progress) / 1000L
                startMs = candidate.coerceAtMost((endMs - 500L).coerceAtLeast(0L))
                videoView.seekTo(startMs.toInt())
                updateRangeLabel()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        seekEnd.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val candidate = (totalDurationMs * progress) / 1000L
                endMs = candidate.coerceAtLeast((startMs + 500L).coerceAtMost(totalDurationMs))
                videoView.seekTo(endMs.toInt())
                updateRangeLabel()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun updateRangeLabel() {
        val s = String.format(Locale.US, "%.1f", startMs / 1000.0)
        val e = String.format(Locale.US, "%.1f", endMs / 1000.0)
        val t = String.format(Locale.US, "%.1f", totalDurationMs / 1000.0)
        tvRangeInfo.text = "Start: ${s}s   |   End: ${e}s   (Total: ${t}s)"
    }

    private fun exportEditedVideo(cutMiddle: Boolean) {
        val srcUri = videoUri ?: return
        Toast.makeText(this, "Processing video...", Toast.LENGTH_SHORT).show()

        Thread {
            val inVideo = copyUriToCache(srcUri, "studio_in.mp4") ?: return@Thread
            val inMusic = musicUri?.let { copyUriToCache(it, "studio_music.m4a") }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outName = "REC_EDIT_$stamp.mp4"
            val outFile = File(cacheDir, outName)

            val ok = processVideo(
                inVideo = inVideo,
                inMusic = inMusic,
                outFile = outFile,
                startUs = startMs * 1000L,
                endUs = endMs * 1000L,
                cutMiddle = cutMiddle,
                muteOriginal = muteOriginal
            )

            if (ok) {
                saveVideoToGallery(outFile, outName)
                runOnUiThread {
                    Toast.makeText(this, "Saved $outName to Movies/Rec!", Toast.LENGTH_SHORT).show()
                    finish()
                }
            } else {
                runOnUiThread {
                    Toast.makeText(this, "Export failed. Try another clip or audio format (m4a/aac).", Toast.LENGTH_LONG).show()
                }
            }
            inVideo.delete()
            inMusic?.delete()
            outFile.delete()
        }.start()
    }

    private fun processVideo(
        inVideo: File,
        inMusic: File?,
        outFile: File,
        startUs: Long,
        endUs: Long,
        cutMiddle: Boolean,
        muteOriginal: Boolean
    ): Boolean {
        return try {
            val vExtractor = MediaExtractor().apply { setDataSource(inVideo.absolutePath) }
            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var srcVideoTrack = -1
            var srcAudioTrack = -1
            var dstVideoTrack = -1
            var dstAudioTrack = -1

            for (i in 0 until vExtractor.trackCount) {
                val fmt = vExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") && srcVideoTrack == -1) {
                    srcVideoTrack = i
                    dstVideoTrack = muxer.addTrack(fmt)
                    vExtractor.selectTrack(i)
                } else if (mime.startsWith("audio/") && srcAudioTrack == -1 && !muteOriginal && inMusic == null) {
                    srcAudioTrack = i
                    dstAudioTrack = muxer.addTrack(fmt)
                    vExtractor.selectTrack(i)
                }
            }

            var mExtractor: MediaExtractor? = null
            var srcMusicTrack = -1
            if (inMusic != null) {
                mExtractor = MediaExtractor().apply { setDataSource(inMusic.absolutePath) }
                for (i in 0 until mExtractor.trackCount) {
                    val fmt = mExtractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        srcMusicTrack = i
                        dstAudioTrack = muxer.addTrack(fmt)
                        mExtractor.selectTrack(i)
                        break
                    }
                }
            }

            muxer.start()
            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()
            var maxVideoPtsUs = 0L
            val cutGapUs = (endUs - startUs).coerceAtLeast(0L)

            if (!cutMiddle) {
                vExtractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            while (true) {
                val size = vExtractor.readSampleData(buf, 0)
                if (size < 0) break
                val pts = vExtractor.sampleTime
                val track = vExtractor.sampleTrackIndex

                val keep = if (!cutMiddle) {
                    pts in startUs..endUs
                } else {
                    pts < startUs || pts > endUs
                }

                if (!cutMiddle && pts > endUs) break

                if (keep) {
                    val newPts = if (!cutMiddle) {
                        (pts - startUs).coerceAtLeast(0L)
                    } else {
                        if (pts < startUs) pts else (pts - cutGapUs).coerceAtLeast(0L)
                    }

                    val dstTrack = if (track == srcVideoTrack) dstVideoTrack else if (track == srcAudioTrack) dstAudioTrack else -1
                    if (dstTrack >= 0) {
                        info.set(
                            0,
                            size,
                            newPts,
                            if ((vExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                        )
                        muxer.writeSampleData(dstTrack, buf, info)
                        if (dstTrack == dstVideoTrack && newPts > maxVideoPtsUs) {
                            maxVideoPtsUs = newPts
                        }
                    }
                }
                vExtractor.advance()
            }

            if (mExtractor != null && srcMusicTrack >= 0 && dstAudioTrack >= 0) {
                while (true) {
                    val size = mExtractor.readSampleData(buf, 0)
                    if (size < 0) break
                    val mPts = mExtractor.sampleTime
                    if (mPts > maxVideoPtsUs) break
                    info.set(0, size, mPts, 0)
                    muxer.writeSampleData(dstAudioTrack, buf, info)
                    mExtractor.advance()
                }
                mExtractor.release()
            }

            vExtractor.release()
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
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(f).use { output -> input.copyTo(output) }
            }
            f
        } catch (_: Exception) {
            null
        }
    }

    private fun saveVideoToGallery(src: File, displayName: String) {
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
