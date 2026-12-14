package com.rec.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhotoEditorActivity : AppCompatActivity() {

    private lateinit var imagePreview: ImageView
    private lateinit var toolControlsContainer: LinearLayout
    private lateinit var btnModeCrop: Button
    private lateinit var btnModeAdjust: Button
    private lateinit var btnModeFilter: Button

    private var sourceBitmap: Bitmap? = null
    private var workingBitmap: Bitmap? = null

    private var selectedFilter = "Original"
    private var brightnessVal = 0f   // -70 to +70
    private var contrastVal = 1f     // 0.7 to 1.4

    private val filterNames = listOf(
        "Original",
        "Light Brown",
        "Warm",
        "Cool",
        "Vintage",
        "Mono"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val uriStr = intent.getStringExtra("photo_uri")
        if (uriStr.isNullOrEmpty()) {
            finish()
            return
        }

        sourceBitmap = contentResolver.openInputStream(Uri.parse(uriStr))?.use {
            BitmapFactory.decodeStream(it)
        }
        if (sourceBitmap == null) {
            Toast.makeText(this, "Could not load photo", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        workingBitmap = sourceBitmap?.copy(Bitmap.Config.ARGB_8888, true)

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

        // Top Header (Clean Samsung Gallery style)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(cardWhite)
            setPadding(24, 24, 24, 24)
        }

        val btnCancel = Button(this).apply {
            text = "Cancel"
            isAllCaps = false
            textSize = 13f
            setBackgroundColor(Color.TRANSPARENT)
            setTextColor(textDark)
            setOnClickListener { finish() }
        }

        val tvTitle = TextView(this).apply {
            text = "Photo Editor"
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
            setTextColor(pink)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { savePhoto() }
        }

        topBar.addView(btnCancel)
        topBar.addView(tvTitle)
        topBar.addView(btnSave)
        root.addView(topBar)

        // Photo Canvas Area
        val canvasArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#E2E8F0"))
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        imagePreview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        canvasArea.addView(imagePreview)
        root.addView(canvasArea)

        // Bottom Controls Dock
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cardWhite)
            setPadding(24, 18, 24, 24)
        }

        toolControlsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 14)
            background = GradientDrawable().apply {
                setColor(ashWhite)
                cornerRadius = 20f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        dock.addView(toolControlsContainer)

        // Mode Tabs: Crop | Adjust | Filters
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        btnModeCrop = Button(this).apply {
            text = "Crop"
            isAllCaps = false
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply { rightMargin = 8 }
            setOnClickListener {
                selectModeTab(0, blue, softBlue, cardWhite)
                showCropControls(blue, textDark, cardWhite)
            }
        }

        btnModeAdjust = Button(this).apply {
            text = "Adjust"
            isAllCaps = false
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply { leftMargin = 4; rightMargin = 4 }
            setOnClickListener {
                selectModeTab(1, blue, softBlue, cardWhite)
                showAdjustControls(blue, textDark)
            }
        }

        btnModeFilter = Button(this).apply {
            text = "Filters"
            isAllCaps = false
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply { leftMargin = 8 }
            setOnClickListener {
                selectModeTab(2, blue, softBlue, cardWhite)
                showFilterControls(blue, textDark, cardWhite)
            }
        }

        modeRow.addView(btnModeCrop)
        modeRow.addView(btnModeAdjust)
        modeRow.addView(btnModeFilter)
        dock.addView(modeRow)

        root.addView(dock)
        setContentView(root)

        selectModeTab(0, blue, softBlue, cardWhite)
        showCropControls(blue, textDark, cardWhite)
        updatePreview()
    }

    private fun selectModeTab(index: Int, activeBg: Int, inactiveBg: Int, activeText: Int) {
        val tabs = listOf(btnModeCrop, btnModeAdjust, btnModeFilter)
        tabs.forEachIndexed { idx, b ->
            if (idx == index) {
                b.backgroundTintList = android.content.res.ColorStateList.valueOf(activeBg)
                b.setTextColor(activeText)
            } else {
                b.backgroundTintList = android.content.res.ColorStateList.valueOf(inactiveBg)
                b.setTextColor(activeBg)
            }
        }
    }

    private fun showCropControls(accent: Int, textDark: Int, cardWhite: Int) {
        toolControlsContainer.removeAllViews()

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val presets = listOf(
            "Rotate" to { rotate90() },
            "1:1" to { cropRatio(1f, 1f) },
            "4:3" to { cropRatio(4f, 3f) },
            "16:9" to { cropRatio(16f, 9f) },
            "Reset" to { resetAll() }
        )

        presets.forEach { (label, action) ->
            val btn = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 12f
                backgroundTintList = android.content.res.ColorStateList.valueOf(cardWhite)
                setTextColor(if (label == "Rotate") accent else textDark)
                layoutParams = LinearLayout.LayoutParams(0, 96, 1f).apply {
                    leftMargin = 3
                    rightMargin = 3
                }
                setOnClickListener { action() }
            }
            row.addView(btn)
        }
        toolControlsContainer.addView(row)
    }

    private fun showAdjustControls(accent: Int, textDark: Int) {
        toolControlsContainer.removeAllViews()

        val tvBright = TextView(this).apply {
            text = "Brightness"
            textSize = 12f
            setTextColor(textDark)
        }
        val seekBright = SeekBar(this).apply {
            max = 140
            progress = (brightnessVal + 70f).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    brightnessVal = (progress - 70).toFloat()
                    updatePreview()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val tvContrast = TextView(this).apply {
            text = "Contrast"
            textSize = 12f
            setTextColor(accent)
            setPadding(0, 8, 0, 0)
        }
        val seekContrast = SeekBar(this).apply {
            max = 70
            progress = ((contrastVal - 0.7f) * 100f).toInt().coerceIn(0, 70)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    contrastVal = 0.7f + (progress / 100f)
                    updatePreview()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        toolControlsContainer.addView(tvBright)
        toolControlsContainer.addView(seekBright)
        toolControlsContainer.addView(tvContrast)
        toolControlsContainer.addView(seekContrast)
    }

    private fun showFilterControls(accent: Int, textDark: Int, cardWhite: Int) {
        toolControlsContainer.removeAllViews()
        val scroll = HorizontalScrollView(this)
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        filterNames.forEach { name ->
            val isSel = name == selectedFilter
            val btn = Button(this).apply {
                text = name
                isAllCaps = false
                textSize = 12f
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (isSel) accent else cardWhite
                )
                setTextColor(if (isSel) Color.WHITE else textDark)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    96
                ).apply { rightMargin = 8 }
                setOnClickListener {
                    selectedFilter = name
                    showFilterControls(accent, textDark, cardWhite)
                    updatePreview()
                }
            }
            strip.addView(btn)
        }
        scroll.addView(strip)
        toolControlsContainer.addView(scroll)
    }

    private fun rotate90() {
        workingBitmap = workingBitmap?.let { bmp ->
            val m = Matrix().apply { postRotate(90f) }
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        updatePreview()
    }

    private fun cropRatio(ratioW: Float, ratioH: Float) {
        val bmp = workingBitmap ?: return
        val targetRatio = ratioW / ratioH
        val currentRatio = bmp.width.toFloat() / bmp.height.toFloat()

        val (cropW, cropH) = if (currentRatio > targetRatio) {
            ((bmp.height * targetRatio).toInt().coerceAtLeast(1)) to bmp.height
        } else {
            bmp.width to ((bmp.width / targetRatio).toInt().coerceAtLeast(1))
        }
        val x = ((bmp.width - cropW) / 2).coerceAtLeast(0)
        val y = ((bmp.height - cropH) / 2).coerceAtLeast(0)
        workingBitmap = Bitmap.createBitmap(bmp, x, y, cropW, cropH)
        updatePreview()
    }

    private fun resetAll() {
        workingBitmap = sourceBitmap?.copy(Bitmap.Config.ARGB_8888, true)
        selectedFilter = "Original"
        brightnessVal = 0f
        contrastVal = 1f
        updatePreview()
        Toast.makeText(this, "Reset to original", Toast.LENGTH_SHORT).show()
    }

    private fun renderFinalBitmap(): Bitmap? {
        val src = workingBitmap ?: return null
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val cm = ColorMatrix()
        when (selectedFilter) {
            "Light Brown" -> cm.set(floatArrayOf(
                1.12f, 0.08f, 0.0f, 0f, 14f,
                0.04f, 1.02f, 0.0f, 0f, 8f,
                0.0f, 0.0f, 0.84f, 0f, -6f,
                0f, 0f, 0f, 1f, 0f
            ))
            "Warm" -> cm.set(floatArrayOf(
                1.16f, 0.04f, 0f, 0f, 12f,
                0f, 1.06f, 0f, 0f, 6f,
                0f, 0f, 0.88f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            ))
            "Cool" -> cm.set(floatArrayOf(
                0.92f, 0f, 0.04f, 0f, 0f,
                0f, 1.02f, 0.05f, 0f, 4f,
                0.04f, 0.06f, 1.16f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f
            ))
            "Vintage" -> cm.set(floatArrayOf(
                1.06f, 0.06f, 0.04f, 0f, 10f,
                0.02f, 1.02f, 0.04f, 0f, 8f,
                0.04f, 0.06f, 0.90f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f
            ))
            "Mono" -> cm.setSaturation(0f)
        }

        val scale = contrastVal
        val translate = brightnessVal + (1f - scale) * 128f
        val adj = ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        ))
        cm.postConcat(adj)

        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun updatePreview() {
        imagePreview.setImageBitmap(renderFinalBitmap())
    }

    private fun savePhoto() {
        val result = renderFinalBitmap() ?: return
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
                result.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            Toast.makeText(this, "Saved $fileName to Pictures/Rec", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
