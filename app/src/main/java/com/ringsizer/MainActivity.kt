package com.ringsizer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var ringView: RingView
    private lateinit var calibView: CalibView
    private lateinit var measurePanel: LinearLayout
    private lateinit var calibPanel: LinearLayout
    private lateinit var resultText: TextView
    private lateinit var calibStatusText: TextView
    private lateinit var calibInstructionText: TextView
    private lateinit var diameterSeek: SeekBar
    private lateinit var calibSeek: SeekBar
    private lateinit var coinDiameterRow: LinearLayout
    private lateinit var coinDiameterText: TextView

    private var pxPerMm: Float = 16f
    private var calibrated: Boolean = false
    private var coinDiameterMm: Double = 24.0
    private var syncingSeek = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ringView = findViewById(R.id.ringView)
        calibView = findViewById(R.id.calibView)
        measurePanel = findViewById(R.id.measurePanel)
        calibPanel = findViewById(R.id.calibPanel)
        resultText = findViewById(R.id.resultText)
        calibStatusText = findViewById(R.id.calibStatusText)
        calibInstructionText = findViewById(R.id.calibInstructionText)
        diameterSeek = findViewById(R.id.diameterSeek)
        calibSeek = findViewById(R.id.calibSeek)
        coinDiameterRow = findViewById(R.id.coinDiameterRow)
        coinDiameterText = findViewById(R.id.coinDiameterText)

        loadCalibration()
        ringView.pxPerMm = pxPerMm
        updateCalibStatus()
        updateResult()
        syncDiameterSeek()

        ringView.onDiameterChanged = {
            syncDiameterSeek()
            updateResult()
        }

        diameterSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !syncingSeek) {
                    // progress 0..120 -> 12.0..24.0 mm in 0.1 steps
                    ringView.diameterMm = RingView.MIN_MM + progress / 10.0
                    updateResult()
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        findViewById<Button>(R.id.plusButton).setOnClickListener {
            ringView.diameterMm += 0.1
            syncDiameterSeek(); updateResult()
        }
        findViewById<Button>(R.id.minusButton).setOnClickListener {
            ringView.diameterMm -= 0.1
            syncDiameterSeek(); updateResult()
        }

        findViewById<Button>(R.id.shareResultButton).setOnClickListener { shareResult() }
        findViewById<Button>(R.id.shareAppButton).setOnClickListener { shareApp() }
        findViewById<Button>(R.id.openCalibButton).setOnClickListener { openCalibration() }
        findViewById<Button>(R.id.cancelCalibButton).setOnClickListener { closeCalibration() }
        findViewById<Button>(R.id.saveCalibButton).setOnClickListener { saveCalibration() }
        findViewById<Button>(R.id.cardModeButton).setOnClickListener {
            setCalibMode(CalibView.Mode.CARD)
        }
        findViewById<Button>(R.id.coinModeButton).setOnClickListener {
            setCalibMode(CalibView.Mode.COIN)
        }
        findViewById<Button>(R.id.coinPlusButton).setOnClickListener {
            coinDiameterMm = (coinDiameterMm + 0.5).coerceAtMost(32.0)
            updateCoinText()
        }
        findViewById<Button>(R.id.coinMinusButton).setOnClickListener {
            coinDiameterMm = (coinDiameterMm - 0.5).coerceAtLeast(15.0)
            updateCoinText()
        }

        calibView.onSizeChanged = { syncCalibSeek() }
        calibSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !syncingSeek) {
                    // progress 0..1000 -> 300..1600 px
                    calibView.sizePx = 300f + progress * 1.3f
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    override fun onBackPressed() {
        if (calibPanel.visibility == View.VISIBLE) {
            closeCalibration()
        } else {
            super.onBackPressed()
        }
    }

    // ---------- calibration ----------

    private fun defaultPxPerMm(): Float {
        val dm = resources.displayMetrics
        val fromXdpi = dm.xdpi / 25.4f
        // xdpi is sometimes reported wrong; fall back to density bucket
        return if (fromXdpi in 5f..40f) fromXdpi else dm.density * 160f / 25.4f
    }

    private fun loadCalibration() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val saved = prefs.getFloat(KEY_PX_PER_MM, 0f)
        if (saved > 0f) {
            pxPerMm = saved
            calibrated = true
        } else {
            pxPerMm = defaultPxPerMm()
            calibrated = false
        }
    }

    private fun updateCalibStatus() {
        calibStatusText.text = if (calibrated) {
            "الشاشة معايَرة ✓ القياس بالحجم الحقيقي"
        } else {
            "بدون معايرة: القياس تقريبي حسب كثافة الشاشة. المعايرة ببطاقة أو عملة أدق."
        }
    }

    private fun openCalibration() {
        measurePanel.visibility = View.GONE
        calibPanel.visibility = View.VISIBLE
        setCalibMode(CalibView.Mode.CARD)
    }

    private fun closeCalibration() {
        calibPanel.visibility = View.GONE
        measurePanel.visibility = View.VISIBLE
    }

    private fun setCalibMode(mode: CalibView.Mode) {
        calibView.mode = mode
        coinDiameterRow.visibility =
            if (mode == CalibView.Mode.COIN) View.VISIBLE else View.GONE
        calibInstructionText.text = when (mode) {
            CalibView.Mode.CARD ->
                "دوّر البطاقة البنكية بحيث يكون ضلعها القصير أفقياً، وحطها على الشاشة فوق المستطيل. " +
                "كبّر وصغّر المستطيل بقرص إصبعين أو بالمنزلق حتى يطابق عرضه عرض الضلع القصير للبطاقة " +
                "(53.98 مم) بالضبط، وبعدها اضغط حفظ المعايرة."
            CalibView.Mode.COIN ->
                "اختار قطر عملتك بالمليمتر بالأزرار، وحط العملة على الشاشة فوق الدائرة. " +
                "كبّر وصغّر الدائرة حتى تطابق العملة بالضبط، وبعدها اضغط حفظ المعايرة."
        }
        // start from the current calibration so it is already close
        val knownMm = if (mode == CalibView.Mode.CARD) CARD_SHORT_MM else coinDiameterMm
        calibView.sizePx = (knownMm * pxPerMm).toFloat()
        syncCalibSeek()
        updateCoinText()
    }

    private fun updateCoinText() {
        coinDiameterText.text =
            "قطر العملة: " + String.format(Locale.US, "%.1f", coinDiameterMm) + " مم"
    }

    private fun syncCalibSeek() {
        syncingSeek = true
        calibSeek.progress = ((calibView.sizePx - 300f) / 1.3f).toInt().coerceIn(0, 1000)
        syncingSeek = false
    }

    private fun saveCalibration() {
        val knownMm = if (calibView.mode == CalibView.Mode.CARD) {
            CARD_SHORT_MM
        } else {
            coinDiameterMm
        }
        pxPerMm = (calibView.sizePx / knownMm).toFloat()
        calibrated = true
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .edit()
            .putFloat(KEY_PX_PER_MM, pxPerMm)
            .apply()
        ringView.pxPerMm = pxPerMm
        updateCalibStatus()
        closeCalibration()
        Toast.makeText(this, "انحفظت المعايرة ✓", Toast.LENGTH_SHORT).show()
    }

    // ---------- measuring ----------

    private fun syncDiameterSeek() {
        syncingSeek = true
        diameterSeek.progress =
            ((ringView.diameterMm - RingView.MIN_MM) * 10).toInt().coerceIn(0, 120)
        syncingSeek = false
    }

    private fun resultString(): String {
        val d = ringView.diameterMm
        val circ = RingSizes.circumferenceMm(d)
        val us = RingSizes.usNearestHalf(d)
        val eu = RingSizes.euIso(d)
        return "القطر الداخلي: " + fmt(d) + " مم\n" +
            "محيط الإصبع: " + fmt(circ) + " مم\n" +
            "المقاس الأمريكي US: " + RingSizes.formatUs(us) + "\n" +
            "المقاس الأوروبي EU/ISO: " + eu
    }

    private fun updateResult() {
        resultText.text = resultString()
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)

    // ---------- sharing ----------

    private fun shareResult() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "قياس الخاتم 💍\n" + resultString())
        }
        startActivity(Intent.createChooser(intent, "مشاركة النتيجة"))
    }

    /** Shares the installed APK file itself only — no link, no text. */
    private fun shareApp() {
        try {
            val source = File(applicationInfo.sourceDir)
            val dir = File(cacheDir, "shared").apply { mkdirs() }
            val dest = File(dir, "RingSizer.apk")
            source.inputStream().use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            val uri = Uri.parse("content://com.ringsizer.shareprovider/RingSizer.apk")
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "مشاركة التطبيق"))
        } catch (e: Exception) {
            Toast.makeText(this, "ما كدرت أشارك التطبيق: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val PREFS = "ring_sizer"
        private const val KEY_PX_PER_MM = "px_per_mm"
        /** Bank card short side in mm (card is 85.60 x 53.98 mm). */
        private const val CARD_SHORT_MM = 53.98
    }
}
