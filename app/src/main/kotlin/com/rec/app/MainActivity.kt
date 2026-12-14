package com.rec.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var btnTabVideos: Button
    private lateinit var btnTabPhotos: Button
    private lateinit var btnTabTools: Button
    private lateinit var btnStartRecording: Button
    private lateinit var pageContainer: LinearLayout
    private lateinit var rgAudioMode: RadioGroup

    private var currentTab = 0 // 0 = Videos, 1 = Photos, 2 = Tools
    private var pendingToolName: String? = null

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateRecordButtonUI()
            refreshCurrentTab()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val mode = selectedAudioMode()
        val micOk = if (mode == 0 || mode == 2) (perms[Manifest.permission.RECORD_AUDIO] ?: false) else true
        if (micOk) {
            requestScreenCapture()
        } else {
            Toast.makeText(this, "Microphone permission is required for voiceover", Toast.LENGTH_SHORT).show()
        }
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, ScreenRecordService::class.java).apply {
                action = ScreenRecordService.ACTION_START
                putExtra(ScreenRecordService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenRecordService.EXTRA_DATA, result.data)
                putExtra(ScreenRecordService.EXTRA_AUDIO_MODE, selectedAudioMode())
            }
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            Toast.makeText(this, "Screen recording permission cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    private val mediaPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        val tool = pendingToolName
        pendingToolName = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && tool != null) {
            when (tool) {
                "Trim Video" -> showTrimDialog(uri)
                "Compress Video" -> compressVideo(uri)
                "Video Editor" -> muteVideo(uri)
                "Photo Editor" -> showPhotoEditorDialog(uri)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnTabVideos = findViewById(R.id.btnTabVideos)
        btnTabPhotos = findViewById(R.id.btnTabPhotos)
        btnTabTools = findViewById(R.id.btnTabTools)
        btnStartRecording = findViewById(R.id.btnStartRecording)
        pageContainer = findViewById(R.id.pageContainer)
        rgAudioMode = findViewById(R.id.rgAudioMode)

        btnTabVideos.setOnClickListener {
            currentTab = 0
            highlightTab(btnTabVideos)
            showVideosPage()
        }

        btnTabPhotos.setOnClickListener {
            currentTab = 1
            highlightTab(btnTabPhotos)
            showPhotosPage()
        }

        btnTabTools.setOnClickListener {
            currentTab = 2
            highlightTab(btnTabTools)
            showToolsPage()
        }

        btnStartRecording.setOnClickListener {
            if (ScreenRecordService.isRecording) {
                val stopIntent = Intent(this, ScreenRecordService::class.java).apply {
                    action = ScreenRecordService.ACTION_STOP
                }
                startService(stopIntent)
            } else {
                checkPermissionsAndStart()
            }
        }

        highlightTab(btnTabVideos)
        showVideosPage()
    }

    private fun selectedAudioMode(): Int {
        return when (rgAudioMode.checkedRadioButtonId) {
            R.id.rbDeviceOnly -> 1
            R.id.rbBothAudio -> 2
            else -> 0 // Voiceover (Mic)
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter("com.rec.app.STATE_CHANGED")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(stateReceiver, filter)
        }
        updateRecordButtonUI()
        refreshCurrentTab()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(stateReceiver)
        } catch (_: Exception) {
        }
    }

    private fun updateRecordButtonUI() {
        if (ScreenRecordService.isRecording) {
            btnStartRecording.text = "Stop Recording"
            btnStartRecording.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.rec_blue)
            )
        } else {
            btnStartRecording.text = "Start Recording"
            btnStartRecording.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.rec_pink)
            )
        }
    }

    private fun refreshCurrentTab() {
        when (currentTab) {
            0 -> showVideosPage()
            1 -> showPhotosPage()
            2 -> showToolsPage()
        }
    }

    private fun checkPermissionsAndStart() {
        val mode = selectedAudioMode()
        val needed = mutableListOf<String>()
        if ((mode == 0 || mode == 2) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            requestScreenCapture()
        }
    }

    private fun requestScreenCapture() {
        val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenCaptureLauncher.launch(mpManager.createScreenCaptureIntent())
    }

    private fun highlightTab(active: Button) {
        val tabs = listOf(btnTabVideos, btnTabPhotos, btnTabTools)
        val blue = ContextCompat.getColor(this, R.color.rec_blue)
        val softBlue = ContextCompat.getColor(this, R.color.rec_blue_soft)
        val white = ContextCompat.getColor(this, R.color.card_white)

        tabs.forEach { tab ->
            if (tab == active) {
                tab.backgroundTintList = android.content.res.ColorStateList.valueOf(blue)
                tab.setTextColor(white)
            } else {
                tab.backgroundTintList = android.content.res.ColorStateList.valueOf(softBlue)
                tab.setTextColor(blue)
            }
        }
    }

    private fun showVideosPage() {
        pageContainer.removeAllViews()
        val videos = loadRecVideos()
        if (videos.isEmpty()) {
            pageContainer.addView(
                makeInfoCard(
                    title = "No Videos Yet",
                    description = "Choose Voiceover, Device, or Both above and tap Start Recording.",
                    accentColor = ContextCompat.getColor(this, R.color.rec_blue)
                )
            )
        } else {
            videos.forEach { (name, uri, sizeMb) ->
                val card = makeInfoCard(
                    title = name,
                    description = "Size: $sizeMb MB  •  Tap to play",
                    accentColor = ContextCompat.getColor(this, R.color.rec_blue)
                )
                card.setOnClickListener { openMedia(uri, "video/mp4") }
                pageContainer.addView(card)
            }
        }
    }

    private fun showPhotosPage() {
        pageContainer.removeAllViews()
        val photos = loadRecPhotos()
        if (photos.isEmpty()) {
            pageContainer.addView(
                makeInfoCard(
                    title = "No Photos Yet",
                    description = "Take screenshots while recording or save edited photos from Tools.",
                    accentColor = ContextCompat.getColor(this, R.color.rec_pink)
                )
            )
        } else {
            photos.forEach { (name, uri, sizeKb) ->
                val card = makeInfoCard(
                    title = name,
                    description = "Size: $sizeKb KB  •  Tap to view",
                    accentColor = ContextCompat.getColor(this, R.color.rec_pink)
                )
                card.setOnClickListener { openMedia(uri, "image/*") }
                pageContainer.addView(card)
            }
        }
    }

    private fun showToolsPage() {
        pageContainer.removeAllViews()
        val tools = listOf(
            "Trim Video" to "Cut start/end seconds and save a new clip",
            "Compress Video" to "Reduce video file size into Movies/Rec",
            "Video Editor" to "Mute audio track and export a clean clip",
            "Photo Editor" to "Rotate or crop screenshot and save to Pictures/Rec"
        )

        tools.forEachIndexed { index, (toolName, toolDesc) ->
            val accent = if (index % 2 == 0) {
                ContextCompat.getColor(this, R.color.rec_blue)
            } else {
                ContextCompat.getColor(this, R.color.rec_pink)
            }
            val card = makeInfoCard(toolName, toolDesc, accent)
            card.setOnClickListener { launchToolPicker(toolName) }
            pageContainer.addView(card)
        }
    }

    private fun launchToolPicker(toolName: String) {
        pendingToolName = toolName
        val mime = if (toolName == "Photo Editor") "image/*" else "video/*"
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = mime
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        mediaPickerLauncher.launch(Intent.createChooser(intent, "Select file for $toolName"))
    }

    private fun showTrimDialog(uri: Uri) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val startInput = EditText(this).apply {
            hint = "Start second (e.g. 0)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("0")
        }
        val endInput = EditText(this).apply {
            hint = "End second (e.g. 15)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("15")
        }
        box.addView(startInput)
        box.addView(endInput)

        AlertDialog.Builder(this)
            .setTitle("Trim Video (Seconds)")
            .setView(box)
            .setPositiveButton("Trim & Save") { _, _ ->
                val startSec = startInput.text.toString().toLongOrNull() ?: 0L
                val endSec = endInput.text.toString().toLongOrNull() ?: 15L
                trimVideo(uri, startSec * 1_000_000L, endSec * 1_000_000L)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun trimVideo(uri: Uri, startUs: Long, endUs: Long) {
        Thread {
            val tempIn = copyUriToCache(uri, "in_trim.mp4") ?: return@Thread
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outName = "REC_TRIM_$stamp.mp4"
            val tempOut = File(cacheDir, outName)

            val ok = muxSegment(tempIn, tempOut, startUs, endUs, includeAudio = true)
            if (ok) {
                saveVideoFileToGallery(tempOut, outName)
                runOnUiThread {
                    Toast.makeText(this, "Saved $outName", Toast.LENGTH_SHORT).show()
                    refreshCurrentTab()
                }
            } else {
                runOnUiThread { Toast.makeText(this, "Could not trim video", Toast.LENGTH_SHORT).show() }
            }
            tempIn.delete()
            tempOut.delete()
        }.start()
    }

    private fun compressVideo(uri: Uri) {
        Thread {
            val tempIn = copyUriToCache(uri, "in_comp.mp4") ?: return@Thread
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outName = "REC_COMP_$stamp.mp4"
            val tempOut = File(cacheDir, outName)

            val ok = muxSegment(tempIn, tempOut, 0L, Long.MAX_VALUE, includeAudio = true)
            if (ok) {
                saveVideoFileToGallery(tempOut, outName)
                runOnUiThread {
                    Toast.makeText(this, "Saved $outName", Toast.LENGTH_SHORT).show()
                    refreshCurrentTab()
                }
            } else {
                runOnUiThread { Toast.makeText(this, "Could not process video", Toast.LENGTH_SHORT).show() }
            }
            tempIn.delete()
            tempOut.delete()
        }.start()
    }

    private fun muteVideo(uri: Uri) {
        Thread {
            val tempIn = copyUriToCache(uri, "in_mute.mp4") ?: return@Thread
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outName = "REC_MUTE_$stamp.mp4"
            val tempOut = File(cacheDir, outName)

            val ok = muxSegment(tempIn, tempOut, 0L, Long.MAX_VALUE, includeAudio = false)
            if (ok) {
                saveVideoFileToGallery(tempOut, outName)
                runOnUiThread {
                    Toast.makeText(this, "Saved muted $outName", Toast.LENGTH_SHORT).show()
                    refreshCurrentTab()
                }
            } else {
                runOnUiThread { Toast.makeText(this, "Could not mute video", Toast.LENGTH_SHORT).show() }
            }
            tempIn.delete()
            tempOut.delete()
        }.start()
    }

    private fun muxSegment(
        inFile: File,
        outFile: File,
        startUs: Long,
        endUs: Long,
        includeAudio: Boolean
    ): Boolean {
        return try {
            val extractor = MediaExtractor().apply { setDataSource(inFile.absolutePath) }
            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackMap = HashMap<Int, Int>()

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") || (includeAudio && mime.startsWith("audio/"))) {
                    val dstTrack = muxer.addTrack(format)
                    trackMap[i] = dstTrack
                    extractor.selectTrack(i)
                }
            }
            muxer.start()

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val buffer = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val sampleTime = extractor.sampleTime
                if (sampleTime > endUs) break
                if (sampleTime >= startUs) {
                    val trackIdx = extractor.sampleTrackIndex
                    val dstTrack = trackMap[trackIdx]
                    if (dstTrack != null) {
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = sampleTime - startUs
                        info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(dstTrack, buffer, info)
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

    private fun showPhotoEditorDialog(uri: Uri) {
        val options = arrayOf("Rotate 90° & Save", "Center Crop (80%) & Save")
        AlertDialog.Builder(this)
            .setTitle("Photo Editor")
            .setItems(options) { _, which ->
                Thread {
                    try {
                        val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                        if (bmp != null) {
                            val edited = if (which == 0) {
                                val m = Matrix().apply { postRotate(90f) }
                                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                            } else {
                                val w = (bmp.width * 0.8f).toInt().coerceAtLeast(1)
                                val h = (bmp.height * 0.8f).toInt().coerceAtLeast(1)
                                val x = ((bmp.width - w) / 2).coerceAtLeast(0)
                                val y = ((bmp.height - h) / 2).coerceAtLeast(0)
                                Bitmap.createBitmap(bmp, x, y, w, h)
                            }
                            saveEditedPhoto(edited)
                            runOnUiThread {
                                Toast.makeText(this, "Edited photo saved to Pictures/Rec", Toast.LENGTH_SHORT).show()
                                refreshCurrentTab()
                            }
                        }
                    } catch (_: Exception) {
                        runOnUiThread { Toast.makeText(this, "Could not edit photo", Toast.LENGTH_SHORT).show() }
                    }
                }.start()
            }
            .show()
    }

    private fun saveEditedPhoto(bitmap: Bitmap) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "SHOT_EDIT_$stamp.png"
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
        }
    }

    private fun saveVideoFileToGallery(src: File, displayName: String) {
        if (!src.exists()) return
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
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "Rec"
            )
            if (!dir.exists()) dir.mkdirs()
            src.copyTo(File(dir, displayName), overwrite = true)
        }
    }

    private fun copyUriToCache(uri: Uri, tempName: String): File? {
        return try {
            val out = File(cacheDir, tempName)
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    private fun loadRecVideos(): List<Triple<String, Uri, String>> {
        val list = mutableListOf<Triple<String, Uri, String>>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE
        )
        val selection = "${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("REC_%")
        val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection, selection, args, sort
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol)
                val sizeBytes = cursor.getLong(sizeCol)
                val sizeMb = String.format(Locale.US, "%.1f", sizeBytes / (1024.0 * 1024.0))
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                list.add(Triple(name, uri, sizeMb))
            }
        }
        return list
    }

    private fun loadRecPhotos(): List<Triple<String, Uri, String>> {
        val list = mutableListOf<Triple<String, Uri, String>>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE
        )
        val selection = "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("SHOT_%")
        val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection, selection, args, sort
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol)
                val sizeBytes = cursor.getLong(sizeCol)
                val sizeKb = (sizeBytes / 1024L).toString()
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                list.add(Triple(name, uri, sizeKb))
            }
        }
        return list
    }

    private fun openMedia(uri: Uri, mimeType: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun makeInfoCard(title: String, description: String, accentColor: Int): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.card_white))
            setPadding(36, 32, 36, 32)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 24
            }
            layoutParams = params

            val titleView = TextView(this@MainActivity).apply {
                text = title
                textSize = 16f
                setTextColor(accentColor)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }

            val descView = TextView(this@MainActivity).apply {
                text = description
                textSize = 13f
                setTextColor(Color.parseColor("#64748B"))
                setPadding(0, 8, 0, 0)
            }

            addView(titleView)
            addView(descView)
        }
    }
}
