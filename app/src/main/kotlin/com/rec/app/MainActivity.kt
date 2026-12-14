package com.rec.app

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var btnTabVideos: Button
    private lateinit var btnTabPhotos: Button
    private lateinit var btnTabTools: Button
    private lateinit var btnStartRecording: Button
    private lateinit var pageContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnTabVideos = findViewById(R.id.btnTabVideos)
        btnTabPhotos = findViewById(R.id.btnTabPhotos)
        btnTabTools = findViewById(R.id.btnTabTools)
        btnStartRecording = findViewById(R.id.btnStartRecording)
        pageContainer = findViewById(R.id.pageContainer)

        btnTabVideos.setOnClickListener {
            highlightTab(active = btnTabVideos)
            showVideosPage()
        }

        btnTabPhotos.setOnClickListener {
            highlightTab(active = btnTabPhotos)
            showPhotosPage()
        }

        btnTabTools.setOnClickListener {
            highlightTab(active = btnTabTools)
            showToolsPage()
        }

        btnStartRecording.setOnClickListener {
            Toast.makeText(
                this,
                "Recording module coming in next step",
                Toast.LENGTH_SHORT
            ).show()
        }

        // Default landing page: Videos
        highlightTab(active = btnTabVideos)
        showVideosPage()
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
        pageContainer.addView(
            makeInfoCard(
                title = "Recorded Videos",
                description = "Your screen recordings will appear here in a clean list.",
                accentColor = ContextCompat.getColor(this, R.color.rec_blue)
            )
        )
    }

    private fun showPhotosPage() {
        pageContainer.removeAllViews()
        pageContainer.addView(
            makeInfoCard(
                title = "Screenshots & Photos",
                description = "Captured screenshots and saved images will appear here.",
                accentColor = ContextCompat.getColor(this, R.color.rec_pink)
            )
        )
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
                Toast.makeText(this, "$toolName selected", Toast.LENGTH_SHORT).show()
            }
            pageContainer.addView(card)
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
                textSize = 17f
                setTextColor(accentColor)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }

            val descView = TextView(this@MainActivity).apply {
                text = description
                textSize = 14f
                setTextColor(Color.parseColor("#64748B"))
                setPadding(0, 8, 0, 0)
            }

            addView(titleView)
            addView(descView)
        }
    }
}
