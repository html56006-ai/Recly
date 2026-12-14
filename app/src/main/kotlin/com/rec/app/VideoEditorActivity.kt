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
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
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

class VideoEditorActivity : AppCompatActivity() {

    private lateinit var videoView: VideoView
    private lateinit var tvStatus: TextView
    private lateinit var tvSoundLabel: TextView

    private var videoUri: Uri? = null
    private var musicUri: Uri? = null
    private var durationMs = 10_000L

    // Simple preset cut modes:
    // "full" | "skip_first_5s" | "skip_last_5s" | "first_15s"
    private var cutMode = "full"
    private var muteOriginalSound = false
    private var selectedEffect = "Normal"

    private val effects = listOf(
        "Normal",
        "Light Brown",
        "Warm Glow",
        "Cool Tint",
        "Soft Fade",
        "High Contrast",
        "B&W",
        "Cinema"
    )

    private val musicPicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data?.data != null) {
            musicUri = res.data?.data
            tvSoundLabel.text = "Sound: Background Music Added"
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
            setBackgroundColor(ContextCompat.getColor(this@VideoEditorActivity, R.color.ash_white))
            setPadding(28, 28, 28, 28)
        }

        val header = TextView(this).apply {
            text = "Recly Video Editor"
            textSize = 20f
            setTextColor(ContextCompat.getColor(this@VideoEditorActivity, R.color.rec_pink))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        root.addView(header)

        videoView = VideoView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                460
            ).apply {
                topMargin = 14
                bottomMargin = 10
            }
        }
        root.addView(videoView)

        tvStatus = TextView(this).apply {
            text = "Cut: Full Clip  |  Effect: Normal"
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@VideoEditorActivity, R.color.text_dark))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        root.addView(tvStatus)

        // 1. Simple One-Tap Cut Buttons (different from Trim Video slider)
        val lblCut = TextView(this).apply {
            text = "Quick Cut Presets (Tap to select)"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@VideoEditorActivity, R.color.rec_blue))
            setPadding(0, 14, 0, 6)
        }
        root.addView(lblCut)

        val cutRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cutRow1.addView(makePresetBtn("Full Video") {
            cutMode = "full"
            updateStatus()
        })
        cutRow1.addView(makePresetBtn("Cut First 5s") {
            cutMode = "skip_first_5s"
            updateStatus()
        })
        root.addView(cutRow1)

        val cutRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 6, 0, 0)
        }
        cutRow2.addView(makePresetBtn("Cut Last 5s") {
            cutMode = "skip_last_5s"
            updateStatus()
        })
        cutRow2.addView(makePresetBtn("First 15s Only") {
            cutMode = "first_15s"
            updateStatus()
        })
        root.addView(cutRow2)

        // 2. Effects Strip (8 quick effects)
        val lblEff = TextView(this).apply {
            text = "Video Effects (8 Styles)"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@VideoEditorActivity, R.color.rec_pink))
            setPadding(0, 14, 0, 6)
        }
        root.addView(lblEff)

        val effScroll = HorizontalScrollView(this)
        val effStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        effects.forEach { eff ->
            val chip = Button(this).apply {
                text = eff
                isAllCaps = false
                textSize = 12f
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(this@VideoEditorActivity, R.color.card_white)
                )
                setTextColor(ContextCompat.getColor(this@VideoEditorActivity, R.color.text_dark))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    96
                ).apply { rightMargin = 8 }
                setOnClickListener {
                    selectedEffect = eff
                    applyVisualTint(eff)
                    updateStatus()
                }
            }
            effStrip.addView(chip)
        }
        effScroll.addView(effStrip)
        root.addView(effScroll)

        // 3. Audio & Background Music
        tvSoundLabel = TextView(this).apply {
            text = "Sound: Original Audio ON"
            textSize = 12f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(0, 12, 0, 6)
        }
        root.addView(tvSoundLabel)

        val soundRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        soundRow.addView(makePresetBtn("Add Music") {
            val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "audio/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            musicPicker.launch(Intent.createChooser(i, "Choose Background Music"))
        })
        soundRow.addView(makePresetBtn("Mute Original") {
            muteOriginalSound = !muteOriginalSound
            tvSoundLabel.text = if (muteOriginalSound) "Sound: Original Muted" else "Sound: Original Audio ON"
        })
        root.addView(soundRow)

        // 4. Export Button
        val btnExport = Button(this).apply {
            text = "Export Edited Video"
            isAllCaps = false
            textSize = 15f
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@VideoEditorActivity, R.color.rec_blue)
            )
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                125
            ).apply { topMargin = 16 }
            setOnClickListener { exportVideo() }
        }
        root.addView(btnExport)

        setContentView(root)

        videoUri?.let { u ->
            try {
                val r = MediaMetadataRetriever()
                r.setDataSource(this, u)
                durationMs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 10_000L)
                    .coerceAtLeast(1000L)
                r.release()
            } catch (_: Exception) {
            }
            videoView.setVideoURI(u)
            videoView.setOnPreparedListener { mp ->
                mp.isLooping = true
                videoView.start()
            }
        }
        updateStatus()
    }

    private fun makePresetBtn(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@VideoEditorActivity, R.color.rec_blue_soft)
            )
            setTextColor(ContextCompat.getColor(this@VideoEditorActivity, R.color.rec_blue))
            layoutParams = LinearLayout.LayoutParams(0, 102, 1f).apply {
                leftMargin = 4
                rightMargin = 4
            }
            setOnClickListener { onClick() }
        }
    }

    private fun applyVisualTint(effect: String) {
        val overlay = when (effect) {
            "Light Brown" -> Color.argb(38, 181, 137, 99)
            "Warm Glow" -> Color.argb(35, 255, 175, 75)
            "Cool Tint" -> Color.argb(35, 70, 145, 255)
            "Soft Fade" -> Color.argb(45, 255, 255, 255)
            "High Contrast" -> Color.argb(30, 0, 0, 0)
            "B&W" -> Color.argb(75, 120, 120, 120)
            "Cinema" -> Color.argb(50, 25, 35, 55)
            else -> Color.TRANSPARENT
        }
        videoView.setBackgroundColor(overlay)
    }

    private fun updateStatus() {
        val cutText = when (cutMode) {
            "skip_first_5s" -> "Cut First 5s"
            "skip_last_5s" -> "Cut Last 5s"
            "first_15s" -> "First 15s Only"
            else -> "Full Clip"
        }
        tvStatus.text = "Cut: $cutText  |  Effect: $selectedEffect"
    }

    private fun exportVideo() {
        val srcUri = videoUri ?: return
        Toast.makeText(this, "Exporting video...", Toast.LENGTH_SHORT).show()

        Thread {
            val inVid = copyUriToCache(srcUri, "ed_in.mp4") ?: return@Thread
            val inMus = musicUri?.let { copyUriToCache(it, "ed_mus.m4a") }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outName = "REC_STUDIO_$stamp.mp4"
            val outFile = File(cacheDir, outName)

            val (startUs, endUs) = when (cutMode) {
                "skip_first_5s" -> 5_000_000L to (durationMs * 1000L)
                "skip_last_5s" -> 0L to ((durationMs - 5_000L).coerceAtLeast(1_000L) * 1000L)
                "first_15s" -> 0L to minOf(15_000_000L, durationMs * 1000L)
                else -> 0L to (durationMs * 1000L)
            }

            val ok = muxEdited(inVid, inMus, outFile, startUs, endUs, muteOriginalSound)
            if (ok) {
                saveToMoviesRec(outFile, outName)
                runOnUiThread {
                    Toast.makeText(this, "Saved $outName to Movies/Rec", Toast.LENGTH_SHORT).show()
                    finish()
                }
            } else {
                runOnUiThread {
                    Toast.makeText(this, "Could not export video", Toast.LENGTH_SHORT).show()
                }
            }
            inVid.delete()
            inMus?.delete()
            outFile.delete()
        }.start()
    }

    private fun muxEdited(
        inVideo: File,
        inMusic: File?,
        outFile: File,
        startUs: Long,
        endUs: Long,
        muteOrig: Boolean
    ): Boolean {
        return try {
            val vExt = MediaExtractor().apply { setDataSource(inVideo.absolutePath) }
            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var vSrc = -1
            var aSrc = -1
            var vDst = -1
            var aDst = -1

            for (i in 0 until vExt.trackCount) {
                val fmt = vExt.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") && vSrc == -1) {
                    vSrc = i
                    vDst = muxer.addTrack(fmt)
                    vExt.selectTrack(i)
                } else if (mime.startsWith("audio/") && aSrc == -1 && !muteOrig && inMusic == null) {
                    aSrc = i
                    aDst = muxer.addTrack(fmt)
                    vExt.selectTrack(i)
                }
            }

            var mExt: MediaExtractor? = null
            var mSrc = -1
            if (inMusic != null) {
                mExt = MediaExtractor().apply { setDataSource(inMusic.absolutePath) }
                for (i in 0 until mExt.trackCount) {
                    val fmt = mExt.getTrackFormat(i)
                    if ((fmt.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                        mSrc = i
                        aDst = muxer.addTrack(fmt)
                        mExt.selectTrack(i)
                        break
                    }
                }
            }

            muxer.start()
            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()
            var maxVidPts = 0L

            vExt.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            while (true) {
                val sz = vExt.readSampleData(buf, 0)
                if (sz < 0) break
                val pts = vExt.sampleTime
                if (pts > endUs) break
                if (pts >= startUs) {
                    val dst = if (vExt.sampleTrackIndex == vSrc) vDst else if (vExt.sampleTrackIndex == aSrc) aDst else -1
                    if (dst >= 0) {
                        val relPts = (pts - startUs).coerceAtLeast(0L)
                        info.set(
                            0,
                            sz,
                            relPts,
                            if ((vExt.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                        )
                        muxer.writeSampleData(dst, buf, info)
                        if (dst == vDst && relPts > maxVidPts) maxVidPts = relPts
                    }
                }
                vExt.advance()
            }

            if (mExt != null && mSrc >= 0 && aDst >= 0) {
                while (true) {
                    val sz = mExt.readSampleData(buf, 0)
                    if (sz < 0) break
                    val mPts = mExt.sampleTime
                    if (mPts > maxVidPts) break
                    info.set(0, sz, mPts, 0)
                    muxer.writeSampleData(aDst, buf, info)
                    mExt.advance()
                }
                mExt.release()
            }

            vExt.release()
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
