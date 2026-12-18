
package com.chessarrow

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val reqProjection = 1

    private val bg = Color.rgb(18, 18, 18)
    private val card = Color.rgb(30, 30, 30)
    private val green = Color.rgb(74, 222, 128)
    private val muted = Color.rgb(170, 170, 170)
    private val white = Color.WHITE

    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var eloText: TextView
    private lateinit var speedButtons: MutableMap<String, Button>

    private var speed = "Normal"
    private var premove = false
    private var autoplay = false

    private val prefs by lazy {
        getSharedPreferences("cfg", MODE_PRIVATE)
    }

    private fun dp(v: Int) =
        (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 16): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun text(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(card)
            setPadding(dp(18), dp(15), dp(18), dp(15))
            layoutParams = LinearLayout.LayoutParams(
                -1, -2
            ).apply {
                topMargin = dp(10)
            }
        }
    }

    private fun actionButton(
        title: String,
        color: Int,
        textColor: Int = white,
        onClick: () -> Unit
    ) = Button(this).apply {
        text = title
        isAllCaps = false
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(textColor)
        background = rounded(color, 14)
        minHeight = dp(48)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        layoutParams = LinearLayout.LayoutParams(
            -1, dp(50)
        ).apply {
            topMargin = dp(9)
        }
        setOnClickListener { onClick() }
    }

    private fun updateStatus(message: String, color: Int) {
        status.text = message
        status.setTextColor(color)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(
                arrayOf("android.permission.POST_NOTIFICATIONS"), 2
            )
        }

        speed = prefs.getString("speed", "Normal") ?: "Normal"
        premove = prefs.getBoolean("premove", false)
        autoplay = prefs.getBoolean("autoplay", false)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(25), dp(25), dp(25), dp(18))
        }

        val scroll = android.widget.ScrollView(this).apply {
            fillViewport = true
            setBackgroundColor(bg)
            addView(root)
        }

        // HEADER
        root.addView(
            text("♞  ChessArrow", 28f, white, true).apply {
                setPadding(0, dp(8), 0, dp(4))
            }
        )

        root.addView(
            text(
                "Shows the best move as an arrow on supported chess boards.\n" +
                    "Start to activate board tracking.",
                13f, muted
            ).apply {
                setPadding(0, dp(5), 0, dp(8))
            }
        )

        // ELO
        val eloCard = card()
        eloText = text("", 15f, green, true)
        eloCard.addView(eloText)

        val eloBar = SeekBar(this).apply {
            max = 24
            progress = ((prefs.getInt("elo", 2400) - 800) / 100)
                .coerceIn(0, 24)
            progressTintList =
                android.content.res.ColorStateList.valueOf(green)
            thumbTintList =
                android.content.res.ColorStateList.valueOf(green)
        }

        fun updateElo() {
            val value = 800 + eloBar.progress * 100
            eloText.text = "Play strength: Elo $value"
            prefs.edit().putInt("elo", value).apply()
        }

        eloBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    updateElo()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }
        )

        eloCard.addView(eloBar)
        root.addView(eloCard)
        updateElo()

        // SPEED MODE
        val speedCard = card()
        speedCard.addView(
            text("Speed Mode", 15f, white, true)
        )

        val speedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        speedButtons = mutableMapOf()

        listOf("Normal", "Fast", "Instant").forEach { mode ->
            val button = Button(this).apply {
                text = mode
                isAllCaps = false
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(
                    0, dp(43), 1f
                ).apply {
                    setMargins(dp(3), dp(12), dp(3), dp(3))
                }

                setOnClickListener {
                    speed = mode
                    prefs.edit().putString("speed", speed).apply()
                    updateSpeedButtons()
                }
            }

            speedButtons[mode] = button
            speedRow.addView(button)
        }

        speedCard.addView(speedRow)
        root.addView(speedCard)
        updateSpeedButtons()

        // FEATURES
        val featuresCard = card()
        featuresCard.addView(
            text("Features", 15f, white, true)
        )

        fun addSwitch(
            title: String,
            initial: Boolean,
            key: String,
            callback: (Boolean) -> Unit
        ) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(5))
            }

            row.addView(
                text(title, 14f, white).apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
            )

            val toggle = android.widget.Switch(this).apply {
                isChecked = initial
                thumbTintList =
                    android.content.res.ColorStateList.valueOf(white)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                    callback(checked)
                }
            }

            row.addView(toggle)
            featuresCard.addView(row)
        }

        addSwitch("Premove", premove, "premove") {
            premove = it
        }

        addSwitch("Autoplay", autoplay, "autoplay") {
            autoplay = it
        }

        root.addView(featuresCard)

        // ACTION BUTTONS
        root.addView(
            actionButton(
                "1. Allow draw over other apps",
                Color.rgb(42, 42, 42)
            ) {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        )

        root.addView(
            actionButton("2. Start", green, Color.BLACK) {
                if (!Settings.canDrawOverlays(this)) {
                    Toast.makeText(
                        this,
                        "Allow overlay permission first",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val manager =
                        getSystemService(MEDIA_PROJECTION_SERVICE)
                            as MediaProjectionManager

                    startActivityForResult(
                        manager.createScreenCaptureIntent(),
                        reqProjection
                    )
                }
            }
        )

        root.addView(
            actionButton(
                "Stop",
                Color.rgb(239, 68, 68)
            ) {
                stopService(Intent(this, ScreenService::class.java))
                updateStatus("Stopped", Color.rgb(239, 68, 68))
            }
        )

        // STATUS
        status = text("Ready", 12f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(5))
        }

        root.addView(status)

        setContentView(scroll)
    }

    private fun updateSpeedButtons() {
        speedButtons.forEach { (name, button) ->
            val selected = name == speed

            button.background = rounded(
                if (selected) green else Color.rgb(42, 42, 42),
                12
            )

            button.setTextColor(
                if (selected) Color.BLACK else Color.LTGRAY
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == reqProjection &&
            resultCode == RESULT_OK &&
            data != null
        ) {
            val intent = Intent(this, ScreenService::class.java)
                .putExtra("code", resultCode)
                .putExtra("data", data)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }

            updateStatus(
                "Running • $speed • Elo ${prefs.getInt("elo", 2400)}",
                green
            )

            moveTaskToBack(true)
        }
    }
}
