package com.rec.app

import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F6F8"))
            setPadding(48, 96, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Rec"
            textSize = 28f
            setTextColor(Color.parseColor("#3B82F6"))
        }

        val subtitle = TextView(this).apply {
            text = "Screen Recorder & Lightweight Studio"
            textSize = 15f
            setTextColor(Color.parseColor("#FF4D8D"))
        }

        layout.addView(title)
        layout.addView(subtitle)
        setContentView(layout)
    }
}
