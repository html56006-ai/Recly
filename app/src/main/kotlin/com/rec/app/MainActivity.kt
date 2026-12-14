package com.rec.app

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var btnTabVideos: Button
    private lateinit var btnTabPhotos: Button
    private lateinit var btnTabTools: Button
    private lateinit var btnStartRecording: Button
    private lateinit var pageContainer: LinearLayout

    private var currentTab = 0 // 0 = Videos, 1 = Photos, 2 = Tools

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateRecordButtonUI()
            refreshCurrentTab()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val micGranted = perms[Manifest.permission.RECORD_AUDIO] ?: false
        if (micGranted) {
            requestScreenCapture()
        } else {
            Toast.makeText(this, "Microphone permission is needed for audio recording", Toast.LENGTH_SHORT).show()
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
            }
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            Toast.makeText(this, "Screen recording permission cancelled", Toast.LENGTH_SHORT).show()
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
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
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
                    title = "No Recorded Videos Yet",
                    description = "Tap Start Recording below to record your screen. Videos save to Movies/Rec.",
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
                card.setOnClickListener {
                    openMedia(uri, "video/mp4")
                }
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
                    title = "No Screenshots Yet",
                    description = "While recording, tap Screenshot from the notification bar to capture your screen.",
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
                card.setOnClickListener {
                    openMedia(uri, "image/png")
                }
                pageContainer.addView(card)
            }
        }
    }

    private fun showToolsPage() {
        pageContainer.removeAllViews()
        val tools = listOf(
            "Trim Video" to "Cut unwanted start or end parts quickly",
            "Compress Video" to "Reduce video file size while keeping clarity",
            "Video Editor" to "Light editing options for your clips",
            "Photo Editor" to "Crop, annotate, or polish screenshots"
        )

        tools.forEachIndexed { index, (toolName, toolDesc) ->
            val accent = if (index % 2 == 0) {
                ContextCompat.getColor(this, R.color.rec_blue)
            } else {
                ContextCompat.getColor(this, R.color.rec_pink)
            }
            val card = makeInfoCard(toolName, toolDesc, accent)
            card.setOnClickListener {
                Toast.makeText(this, "Next step: $toolName engine", Toast.LENGTH_SHORT).show()
            }
            pageContainer.addView(card)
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
        } catch (e: Exception) {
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
