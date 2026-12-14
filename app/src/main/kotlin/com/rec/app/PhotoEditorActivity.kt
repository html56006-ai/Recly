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
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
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
    private lateinit var seekBrightness: SeekBar
    private var baseBitmap: Bitmap? = null
    private var currentFilterIndex = 0
    private var brightnessOffset = 0f // -80 to +80

    private val filters = listOf(
        "Original",
        "Light Brown",
        "Warm Sepia",
        "Golden Sun",
        "Vintage Film",
        "Soft Peach",
        "Cool Sky",
        "Rose Pink",
        "Mint Fresh",
        "High Contrast",
        "B&W Classic",
        "Noir Dark"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val uriStr = intent.getStringExtra("photo_uri")
        if (uriStr.isNullOrEmpty()) {
            finish()
            return
        }

        baseBitmap = contentResolver.openInputStream(Uri.parse(uriStr))?.use {
            BitmapFactory.decodeStream(it)
        }
        if (baseBitmap == null) {
            Toast.makeText(this, "Could not open photo", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@PhotoEditorActivity, R.color.ash_white))
            setPadding(28, 28, 28, 28)
        }

        val title = TextView(this).apply {
            text = "Touch Photo Studio"
            textSize = 20f
            setTextColor(ContextCompat.getColor(this@PhotoEditorActivity, R.color.rec_pink))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        root.addView(title)

        imagePreview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.parseColor("#E2E8F0"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = 16
                bottomMargin = 16
            }
        }
        root.addView(imagePreview)

        // Crop & Rotate Touch Row
        val cropRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val btnRotate = makeSmallBtn("Rotate 90°", R.color.rec_blue_soft, R.color.rec_blue) {
            baseBitmap = baseBitmap?.let { bmp ->
                val m = Matrix().apply { postRotate(90f) }
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            renderPreview()
        }

        val btnCropSquare = makeSmallBtn("Crop 1:1", R.color.rec_blue_soft, R.color.rec_blue) {
            baseBitmap = baseBitmap?.let { bmp ->
                val side = minOf(bmp.width, bmp.height)
                val x = (bmp.width - side) / 2
                val y = (bmp.height - side) / 2
                Bitmap.createBitmap(bmp, x, y, side, side)
            }
            renderPreview()
        }

        val btnCropWide = makeSmallBtn("Crop 16:9", R.color.rec_blue_soft, R.color.rec_blue) {
            baseBitmap = baseBitmap?.let { bmp ->
                val targetH = (bmp.width * 9 / 16).coerceAtMost(bmp.height)
                val y = (bmp.height - targetH) / 2
                Bitmap.createBitmap(bmp, 0, y, bmp.width, targetH)
            }
            renderPreview()
        }

        cropRow.addView(btnRotate)
        cropRow.addView(btnCropSquare)
        cropRow.addView(btnCropWide)
        root.addView(cropRow)

        // Brightness Slider
        val lblBright = TextView(this).apply {
            text = "Slide Brightness"
            textSize = 12f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(0, 14, 0, 4)
        }
        root.addView(lblBright)

        seekBrightness = SeekBar(this).apply {
            max = 160
            progress = 80
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    brightnessOffset = (progress - 80).toFloat()
                    renderPreview()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(seekBrightness)

        // 12 Effects Horizontal Touch Strip
        val lblEffects = TextView(this).apply {
            text = "Effects & Color Filters (12 Presets)"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@PhotoEditorActivity, R.color.rec_blue))
            setPadding(0, 12, 0, 6)
        }
        root.addView(lblEffects)

        val hScroll = HorizontalScrollView(this)
        val filterStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        filters.forEachIndexed { idx, name ->
            val chip = Button(this).apply {
                text = name
                isAllCaps = false
                textSize = 12f
                backgroundTintList = android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(this@PhotoEditorActivity, R.color.card_white)
                )
                setTextColor(ContextCompat.getColor(this@PhotoEditorActivity, R.color.text_dark))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    100
                ).apply { rightMargin = 10 }
                setOnClickListener {
                    currentFilterIndex = idx
                    renderPreview()
                }
            }
            filterStrip.addView(chip)
        }
        hScroll.addView(filterStrip)
        root.addView(hScroll)

        // Save Button
        val btnSave = Button(this).apply {
            text = "Save Edited Photo"
            isAllCaps = false
            textSize = 15f
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@PhotoEditorActivity, R.color.rec_pink)
            )
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                130
            ).apply { topMargin = 18 }
            setOnClickListener { saveFinalImage() }
        }
        root.addView(btnSave)

        setContentView(root)
        renderPreview()
    }

    private fun makeSmallBtn(label: String, bgRes: Int, txtRes: Int, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@PhotoEditorActivity, bgRes)
            )
            setTextColor(ContextCompat.getColor(this@PhotoEditorActivity, txtRes))
            layoutParams = LinearLayout.LayoutParams(0, 105, 1f).apply {
                leftMargin = 6
                rightMargin = 6
            }
            setOnClickListener { onClick() }
        }
    }

    private fun buildFilteredBitmap(): Bitmap? {
        val src = baseBitmap ?: return null
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val cm = ColorMatrix()
        when (currentFilterIndex) {
            1 -> cm.set(floatArrayOf( // Light Brown
                1.12f, 0.08f, 0.0f, 0f, 14f,
                0.04f, 1.02f, 0.0f, 0f, 8f,
                0.0f, 0.0f, 0.84f, 0f, -6f,
                0f, 0f, 0f, 1f, 0f
            ))
            2 -> cm.set(floatArrayOf( // Warm Sepia
                1.2f, 0.15f, 0.05f, 0f, 10f,
                0.08f, 1.05f, 0.05f, 0f, 5f,
                0.02f, 0.05f, 0.78f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            ))
            3 -> cm.set(floatArrayOf( // Golden Sun
                1.18f, 0.05f, 0f, 0f, 16f,
                0f, 1.10f, 0f, 0f, 10f,
                0f, 0f, 0.88f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            ))
            4 -> cm.set(floatArrayOf( // Vintage Film
                1.05f, 0.05f, 0.05f, 0f, 12f,
                0.02f, 1.02f, 0.04f, 0f, 10f,
                0.05f, 0.08f, 0.92f, 0f, 16f,
                0f, 0f, 0f, 1f, 0f
            ))
            5 -> cm.set(floatArrayOf( // Soft Peach
                1.14f, 0.06f, 0.02f, 0f, 14f,
                0.02f, 1.03f, 0.02f, 0f, 6f,
                0.02f, 0.02f, 0.95f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f
            ))
            6 -> cm.set(floatArrayOf( // Cool Sky
                0.90f, 0f, 0.05f, 0f, 0f,
                0f, 1.02f, 0.06f, 0f, 4f,
                0.05f, 0.08f, 1.20f, 0f, 14f,
                0f, 0f, 0f, 1f, 0f
            ))
            7 -> cm.set(floatArrayOf( // Rose Pink
                1.16f, 0.04f, 0.06f, 0f, 12f,
                0f, 0.96f, 0.04f, 0f, 0f,
                0.05f, 0.02f, 1.08f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            ))
            8 -> cm.set(floatArrayOf( // Mint Fresh
                0.92f, 0.04f, 0f, 0f, 0f,
                0.04f, 1.14f, 0.04f, 0f, 8f,
                0.02f, 0.06f, 1.04f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f
            ))
            9 -> cm.set(floatArrayOf( // High Contrast
                1.28f, 0f, 0f, 0f, -24f,
                0f, 1.28f, 0f, 0f, -24f,
                0f, 0f, 1.28f, 0f, -24f,
                0f, 0f, 0f, 1f, 0f
            ))
            10 -> cm.setSaturation(0f) // B&W Classic
            11 -> { // Noir Dark
                cm.setSaturation(0f)
                val contrast = ColorMatrix(floatArrayOf(
                    1.35f, 0f, 0f, 0f, -35f,
                    0f, 1.35f, 0f, 0f, -35f,
                    0f, 0f, 1.35f, 0f, -35f,
                    0f, 0f, 0f, 1f, 0f
                ))
                cm.postConcat(contrast)
            }
        }

        val brightMatrix = ColorMatrix(floatArrayOf(
            1f, 0f, 0f, 0f, brightnessOffset,
            0f, 1f, 0f, 0f, brightnessOffset,
            0f, 0f, 1f, 0f, brightnessOffset,
            0f, 0f, 0f, 1f, 0f
        ))
        cm.postConcat(brightMatrix)

        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun renderPreview() {
        imagePreview.setImageBitmap(buildFilteredBitmap())
    }

    private fun saveFinalImage() {
        val result = buildFilteredBitmap() ?: return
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
            Toast.makeText(this, "Saved $fileName to Pictures/Rec!", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
