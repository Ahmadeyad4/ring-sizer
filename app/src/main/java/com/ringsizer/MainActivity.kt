package com.ringsizer

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var ringView: RingView
    private lateinit var calibView: CalibView
    private lateinit var measurePanel: LinearLayout
    private lateinit var calibPanel: LinearLayout
    private lateinit var settingsPanel: View
    private lateinit var savedList: LinearLayout
    private lateinit var savedEmptyText: TextView
    private lateinit var resultText: TextView
    private lateinit var receivedText: TextView
    private lateinit var calibStatusText: TextView
    private lateinit var calibInstructionText: TextView
    private lateinit var diameterSeek: SeekBar
    private lateinit var lockBar: LinearLayout
    private lateinit var plusButton: Button
    private lateinit var minusButton: Button
    private lateinit var calibSeek: SeekBar
    private lateinit var coinDiameterRow: LinearLayout
    private lateinit var coinDiameterText: TextView

    private lateinit var currentVersionText: TextView
    private lateinit var updateStatusText: TextView
    private lateinit var updateChangelogText: TextView
    private lateinit var updateProgressBar: ProgressBar
    private lateinit var checkUpdateButton: Button
    private lateinit var downloadUpdateButton: Button

    private var pxPerMm: Float = 16f
    private var calibrated: Boolean = false
    private var coinDiameterMm: Double = 24.0
    private var syncingSeek = false
    private var receivedName: String? = null
    /** True while a received / saved measurement is locked on the circle. */
    private var measureLocked = false

    // update state
    private var latestTag: String? = null
    private var latestApkUrl: String? = null
    private var latestApkSize: Long = -1L
    private var updateBusy = false
    private var pendingInstall = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ringView = findViewById(R.id.ringView)
        calibView = findViewById(R.id.calibView)
        measurePanel = findViewById(R.id.measurePanel)
        calibPanel = findViewById(R.id.calibPanel)
        settingsPanel = findViewById(R.id.settingsPanel)
        savedList = findViewById(R.id.savedList)
        savedEmptyText = findViewById(R.id.savedEmptyText)
        resultText = findViewById(R.id.resultText)
        receivedText = findViewById(R.id.receivedText)
        calibStatusText = findViewById(R.id.calibStatusText)
        calibInstructionText = findViewById(R.id.calibInstructionText)
        diameterSeek = findViewById(R.id.diameterSeek)
        lockBar = findViewById(R.id.lockBar)
        plusButton = findViewById(R.id.plusButton)
        minusButton = findViewById(R.id.minusButton)
        calibSeek = findViewById(R.id.calibSeek)
        coinDiameterRow = findViewById(R.id.coinDiameterRow)
        coinDiameterText = findViewById(R.id.coinDiameterText)
        currentVersionText = findViewById(R.id.currentVersionText)
        updateStatusText = findViewById(R.id.updateStatusText)
        updateChangelogText = findViewById(R.id.updateChangelogText)
        updateProgressBar = findViewById(R.id.updateProgressBar)
        checkUpdateButton = findViewById(R.id.checkUpdateButton)
        downloadUpdateButton = findViewById(R.id.downloadUpdateButton)
        currentVersionText.text = "الإصدار الحالي: v" + installedVersionCode()
        checkUpdateButton.setOnClickListener { checkForUpdate() }
        downloadUpdateButton.setOnClickListener { downloadUpdate() }

        loadCalibration()
        ringView.pxPerMm = pxPerMm
        updateCalibStatus()
        updateResult()
        syncDiameterSeek()

        ringView.onDiameterChanged = {
            clearReceived()
            syncDiameterSeek()
            updateResult()
        }

        diameterSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !syncingSeek) {
                    if (measureLocked) {
                        syncDiameterSeek() // snap back, locked size never moves
                        return
                    }
                    // progress 0..120 -> 12.0..24.0 mm in 0.1 steps
                    ringView.diameterMm = RingView.MIN_MM + progress / 10.0
                    clearReceived()
                    updateResult()
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        plusButton.setOnClickListener {
            if (measureLocked) return@setOnClickListener
            ringView.diameterMm += 0.1
            clearReceived()
            syncDiameterSeek(); updateResult()
        }
        minusButton.setOnClickListener {
            if (measureLocked) return@setOnClickListener
            ringView.diameterMm -= 0.1
            clearReceived()
            syncDiameterSeek(); updateResult()
        }
        findViewById<Button>(R.id.unlockButton).setOnClickListener { unlockMeasure() }

        findViewById<Button>(R.id.settingsButton).setOnClickListener { openSettings() }
        findViewById<Button>(R.id.settingsBackButton).setOnClickListener { closeSettings() }
        findViewById<Button>(R.id.saveMeasureButton).setOnClickListener { askSaveMeasure() }
        findViewById<Button>(R.id.shareResultButton).setOnClickListener {
            shareMeasure(receivedName ?: "", ringView.diameterMm)
        }
        findViewById<Button>(R.id.shareMeasureButton).setOnClickListener {
            shareMeasure(receivedName ?: "", ringView.diameterMm)
        }
        findViewById<Button>(R.id.enterCodeButton).setOnClickListener { askEnterCode() }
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

        handleMeasureIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleMeasureIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Back from the "allow installing apps" settings screen:
        // if the user allowed it, open the installer right away.
        if (pendingInstall && canInstallPackages()) {
            pendingInstall = false
            openInstaller()
        }
    }

    override fun onBackPressed() {
        when {
            calibPanel.visibility == View.VISIBLE -> closeCalibration()
            settingsPanel.visibility == View.VISIBLE -> closeSettings()
            else -> super.onBackPressed()
        }
    }

    // ---------- settings / saved measurements ----------

    private fun openSettings() {
        renderSavedList()
        measurePanel.visibility = View.GONE
        calibPanel.visibility = View.GONE
        settingsPanel.visibility = View.VISIBLE
    }

    private fun closeSettings() {
        settingsPanel.visibility = View.GONE
        calibPanel.visibility = View.GONE
        measurePanel.visibility = View.VISIBLE
    }

    private fun savedMeasurements(): JSONArray {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_SAVED, "[]") ?: "[]"
        return try { JSONArray(raw) } catch (e: Exception) { JSONArray() }
    }

    private fun storeSavedMeasurements(list: JSONArray) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_SAVED, list.toString()).apply()
    }

    private fun askSaveMeasure() {
        val input = EditText(this).apply {
            hint = "مثال: قياس خاتمي / قياس خاتم زوجتي"
            setSingleLine(true)
            receivedName?.let { setText(it); setSelection(it.length) }
        }
        AlertDialog.Builder(this)
            .setTitle("حفظ القياس")
            .setMessage(resultString() + "\n\nسمِّ هذا القياس:")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val name = input.text.toString().trim()
                    .ifEmpty { "قياس بدون اسم" }
                val list = savedMeasurements()
                list.put(JSONObject().apply {
                    put("name", name)
                    put("diameterMm", ringView.diameterMm)
                    put("time", System.currentTimeMillis())
                })
                storeSavedMeasurements(list)
                Toast.makeText(this, "انحفظ «" + name + "» ✓", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun renderSavedList() {
        savedList.removeAllViews()
        val list = savedMeasurements()
        savedEmptyText.visibility = if (list.length() == 0) View.VISIBLE else View.GONE
        val dateFmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val name = item.optString("name", "قياس بدون اسم")
            val d = item.optDouble("diameterMm", 0.0)
            val date = dateFmt.format(Date(item.optLong("time", 0L)))
            val info = TextView(this).apply {
                text = name + "\nالقطر " + fmt(d) + " مم • US " +
                    RingSizes.formatUs(RingSizes.usNearestHalf(d)) +
                    " • EU " + RingSizes.euIso(d) + " • " + date
                textSize = 15f
                setPadding(24, 16, 24, 16)
                setBackgroundColor(0xFFFFFFFF.toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 8 }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val showButton = Button(this).apply {
                text = "عرض على الدائرة"
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
                setOnClickListener {
                    ringView.diameterMm = d
                    receivedName = name
                    syncDiameterSeek(); updateResult(); closeSettings()
                    lockMeasure()
                    Toast.makeText(
                        this@MainActivity, "«" + name + "» على الدائرة 🔒 مقفل",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            val shareButton = Button(this).apply {
                text = "مشاركة"
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
                setOnClickListener { shareMeasure(name, d) }
            }
            val deleteButton = Button(this).apply {
                text = "حذف"
                setOnClickListener {
                    val current = savedMeasurements()
                    val kept = JSONArray()
                    for (j in 0 until current.length()) {
                        if (j != i) kept.put(current.get(j))
                    }
                    storeSavedMeasurements(kept)
                    renderSavedList()
                    Toast.makeText(
                        this@MainActivity, "انحذف «" + name + "»",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            row.addView(showButton); row.addView(shareButton); row.addView(deleteButton)
            savedList.addView(info); savedList.addView(row)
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
        settingsPanel.visibility = View.GONE
        calibPanel.visibility = View.VISIBLE
        setCalibMode(CalibView.Mode.CARD)
    }

    private fun closeCalibration() {
        calibPanel.visibility = View.GONE
        settingsPanel.visibility = View.GONE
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

    // ---------- sharing a measurement ----------
    // She measures on her phone, taps "مشاركة القياس" and sends the
    // message (link + short code) by Telegram/WhatsApp. He taps the
    // link and the app opens here with the circle set to her size,
    // ready to save under her name and match a new ring against it.

    private fun measureLink(name: String, diameterMm: Double): String {
        // https link so Telegram/WhatsApp make it tappable. The
        // GitHub Pages page (docs/measure.html) forwards to
        // ringsizer://measure?... and shows the measurement plus
        // the manual code when the app is not installed. The app
        // also claims this https URL directly in the manifest.
        val builder = Uri.Builder()
            .scheme("https").authority("ahmadeyad4.github.io")
            .appendPath("ring-sizer").appendPath("measure.html")
            .appendQueryParameter("d", fmt(diameterMm))
            // Exact sizes ride along so the web page shows the same
            // numbers as the message (rounding d alone can shift EU).
            .appendQueryParameter(
                "us", RingSizes.formatUs(RingSizes.usNearestHalf(diameterMm))
            )
            .appendQueryParameter("eu", RingSizes.euIso(diameterMm).toString())
        if (name.isNotBlank()) builder.appendQueryParameter("name", name)
        return builder.build().toString()
    }

    /** Short manual code, e.g. 17.3 mm -> R-173 */
    private fun measureCode(diameterMm: Double): String =
        "R-" + Math.round(diameterMm * 10)

    private fun measureMessage(name: String, diameterMm: Double): String {
        val title = if (name.isBlank()) "قياس خاتمي" else name
        return "💍 " + title + "\n" +
            "القطر الداخلي: " + fmt(diameterMm) + " مم\n" +
            "المقاس الأمريكي US: " +
            RingSizes.formatUs(RingSizes.usNearestHalf(diameterMm)) + "\n" +
            "المقاس الأوروبي EU: " + RingSizes.euIso(diameterMm) + "\n" +
            "افتح القياس بتطبيق قياس الخاتم:\n" +
            measureLink(name, diameterMm) + "\n" +
            "إذا الرابط ما اشتغل، افتح التطبيق واضغط ☰ ثم «إدخال رمز قياس وصلني» واكتب: " +
            measureCode(diameterMm)
    }

    private fun qrBitmap(text: String, sizePx: Int): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    private fun shareMeasure(initialName: String, diameterMm: Double) {
        val density = resources.displayMetrics.density
        val nameInput = EditText(this).apply {
            hint = "اسم القياس (مثال: قياس خاتمي)"
            setSingleLine(true)
            setText(initialName)
            setSelection(initialName.length)
        }
        val qrImage = ImageView(this).apply {
            val side = (220 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(side, side).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                topMargin = (8 * density).toInt()
            }
        }
        val preview = TextView(this).apply {
            textSize = 14f
            setPadding(0, (8 * density).toInt(), 0, 0)
        }
        fun refresh() {
            val name = nameInput.text.toString().trim()
            preview.text = measureMessage(name, diameterMm)
            qrBitmap(measureLink(name, diameterMm), 512)?.let { qrImage.setImageBitmap(it) }
        }
        nameInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        refresh()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(nameInput); addView(qrImage); addView(preview)
        }
        AlertDialog.Builder(this)
            .setTitle("📤 مشاركة القياس")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton("مشاركة") { _, _ ->
                val name = nameInput.text.toString().trim()
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, measureMessage(name, diameterMm))
                }
                startActivity(Intent.createChooser(intent, "مشاركة القياس"))
            }
            .setNeutralButton("نسخ الرسالة") { _, _ ->
                val name = nameInput.text.toString().trim()
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("قياس الخاتم", measureMessage(name, diameterMm))
                )
                Toast.makeText(this, "انسخت الرسالة ✓ الصقها بتيليغرام أو واتساب", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    /** Opens a received measurement: circle set to her size, ready to save. */
    private fun applyReceivedMeasure(diameterMm: Double, name: String?) {
        ringView.diameterMm = diameterMm
        receivedName = name?.trim()?.ifEmpty { null }
        syncDiameterSeek(); updateResult()
        settingsPanel.visibility = View.GONE
        calibPanel.visibility = View.GONE
        measurePanel.visibility = View.VISIBLE
        val title = receivedName ?: "قياس وصلّك"
        receivedText.text = "📩 " + title + ": القطر " + fmt(ringView.diameterMm) +
            " مم • US " + RingSizes.formatUs(RingSizes.usNearestHalf(ringView.diameterMm)) +
            " • EU " + RingSizes.euIso(ringView.diameterMm) +
            "\nالدائرة مضبوطة على القياس ومقفلة 🔒 ما تتغير باللمس. اضغط «حفظ القياس» حتى يبقى عندك."
        receivedText.visibility = View.VISIBLE
        lockMeasure()
    }

    /**
     * Locks the circle on a received / saved measurement: pinch,
     * slider, +/- and accidental touches change nothing. Saving and
     * sharing stay available. Only the explicit unlock button frees it.
     */
    private fun lockMeasure() {
        measureLocked = true
        ringView.locked = true
        diameterSeek.isEnabled = false
        plusButton.isEnabled = false
        minusButton.isEnabled = false
        lockBar.visibility = View.VISIBLE
    }

    /** Deliberate unlock: back to free measuring at the same size. */
    private fun unlockMeasure() {
        measureLocked = false
        ringView.locked = false
        diameterSeek.isEnabled = true
        plusButton.isEnabled = true
        minusButton.isEnabled = true
        lockBar.visibility = View.GONE
        clearReceived()
        Toast.makeText(this, "انفتح القفل 🔓 تكدر تقيس من جديد", Toast.LENGTH_SHORT).show()
    }

    private fun clearReceived() {
        if (receivedText.visibility == View.VISIBLE) {
            receivedText.visibility = View.GONE
            receivedName = null
        }
    }

    private fun handleMeasureIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val fromScheme = data.scheme == "ringsizer" && data.host == "measure"
        val fromHttps = data.scheme == "https" &&
            data.host == "ahmadeyad4.github.io" &&
            data.path == "/ring-sizer/measure.html"
        if (!fromScheme && !fromHttps) return
        val d = data.getQueryParameter("d")?.toDoubleOrNull() ?: return
        if (d in RingView.MIN_MM..RingView.MAX_MM) {
            applyReceivedMeasure(d, data.getQueryParameter("name"))
        }
    }

    /** Manual fallback: type/paste the short code (or the whole message). */
    private fun askEnterCode() {
        val input = EditText(this).apply {
            hint = "مثال: R-173"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("إدخال رمز قياس وصلني")
            .setMessage("اكتب الرمز اللي وصلّك بالرسالة، أو الصق الرسالة كلها هنا:")
            .setView(input)
            .setPositiveButton("افتح القياس") { _, _ ->
                val text = input.text.toString()
                val fromLink = Regex("""[?&]d=([0-9]+(?:\.[0-9]+)?)""")
                    .find(text)?.groupValues?.get(1)?.toDoubleOrNull()
                val fromCode = Regex("""[Rr]-?(\d{3})""")
                    .find(text)?.groupValues?.get(1)?.toDoubleOrNull()?.div(10.0)
                val d = fromLink ?: fromCode
                if (d != null && d in RingView.MIN_MM..RingView.MAX_MM) {
                    applyReceivedMeasure(d, null)
                } else {
                    Toast.makeText(
                        this, "الرمز مو صحيح، تأكد منه وجرّب مرة ثانية",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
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

    // ---------- in-app updates ----------
    // Checks GitHub releases for Ahmadeyad4/ring-sizer, downloads the
    // new RingSizer.apk inside the app and opens the system installer,
    // so the user never has to visit the GitHub website.

    private fun installedVersionCode(): Long {
        return try {
            val info = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        } catch (e: Exception) {
            0L
        }
    }

    private fun setUpdateStatus(text: String) {
        updateStatusText.text = text
        updateStatusText.visibility = View.VISIBLE
    }

    private fun setUpdateBusy(busy: Boolean) {
        updateBusy = busy
        checkUpdateButton.isEnabled = !busy
        downloadUpdateButton.isEnabled = !busy
    }

    private fun checkForUpdate() {
        if (updateBusy) return
        setUpdateBusy(true)
        downloadUpdateButton.visibility = View.GONE
        updateChangelogText.visibility = View.GONE
        updateProgressBar.visibility = View.GONE
        setUpdateStatus("دا أفحص أكو تحديث جديد…")
        Thread {
            try {
                val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 15000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "RingSizer")
                }
                if (conn.responseCode != 200) {
                    throw Exception("HTTP " + conn.responseCode)
                }
                val json = conn.inputStream.bufferedReader().use { it.readText() }
                val release = JSONObject(json)
                val tag = release.optString("tag_name")
                val body = release.optString("body").trim()
                var apkUrl: String? = null
                var apkSize = -1L
                val assets = release.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.optString("name") == "RingSizer.apk") {
                            apkUrl = asset.optString("browser_download_url")
                            apkSize = asset.optLong("size", -1L)
                            break
                        }
                    }
                }
                val latestNumber = tag.filter { it.isDigit() }.toLongOrNull() ?: 0L
                val current = installedVersionCode()
                runOnUiThread {
                    setUpdateBusy(false)
                    when {
                        apkUrl == null ->
                            setUpdateStatus("ما لكيت ملف التثبيت بالإصدار الأخير، جرّب بعد شوية.")
                        latestNumber > current -> {
                            latestTag = tag
                            latestApkUrl = apkUrl
                            latestApkSize = apkSize
                            setUpdateStatus("اكو تحديث جديد: " + tag + " (إصدارك الحالي v" + current + ")")
                            if (body.isNotEmpty()) {
                                updateChangelogText.text = body
                                updateChangelogText.visibility = View.VISIBLE
                            }
                            downloadUpdateButton.visibility = View.VISIBLE
                        }
                        else ->
                            setUpdateStatus("أنت على آخر إصدار ✓ (v" + current + ")")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setUpdateBusy(false)
                    setUpdateStatus("ما كدرت أفحص التحديث. تأكد أكو إنترنت وجرّب مرة ثانية.")
                }
            }
        }.start()
    }

    private fun downloadUpdate() {
        val url = latestApkUrl ?: return
        if (updateBusy) return
        setUpdateBusy(true)
        updateProgressBar.progress = 0
        updateProgressBar.visibility = View.VISIBLE
        setUpdateStatus("دا أنزّل التحديث " + (latestTag ?: "") + "… 0٪")
        Thread {
            try {
                val dir = File(cacheDir, "shared").apply { mkdirs() }
                val tmp = File(dir, "RingSizer-update.apk.part")
                val dest = File(dir, "RingSizer-update.apk")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "RingSizer")
                }
                if (conn.responseCode != 200) {
                    throw Exception("HTTP " + conn.responseCode)
                }
                val total = if (latestApkSize > 0) latestApkSize else conn.contentLengthLong
                var done = 0L
                conn.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt().coerceIn(0, 100)
                                runOnUiThread {
                                    updateProgressBar.progress = pct
                                    setUpdateStatus(
                                        "دا أنزّل التحديث " + (latestTag ?: "") + "… " + pct + "٪"
                                    )
                                }
                            }
                        }
                    }
                }
                if (total > 0 && done != total) {
                    throw Exception("incomplete download")
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                runOnUiThread {
                    setUpdateBusy(false)
                    updateProgressBar.visibility = View.GONE
                    setUpdateStatus("نزل التحديث ✓ دا أفتح التثبيت…")
                    installDownloadedUpdate()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setUpdateBusy(false)
                    updateProgressBar.visibility = View.GONE
                    setUpdateStatus("ما كمل تحميل التحديث. تأكد أكو إنترنت وجرّب مرة ثانية.")
                }
            }
        }.start()
    }

    private fun canInstallPackages(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            packageManager.canRequestPackageInstalls()
    }

    private fun installDownloadedUpdate() {
        if (canInstallPackages()) {
            openInstaller()
            return
        }
        // Android needs a one-time allowance for this app to install
        // packages. Explain, then open that exact settings screen;
        // onResume continues to the installer once allowed.
        pendingInstall = true
        setUpdateStatus(
            "حتى يثبّت التحديث، اسمح لقياس الخاتم بتثبيت التطبيقات من الشاشة اللي راح تفتح، وبعدها ارجع هنا."
        )
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + packageName)
            )
            startActivity(intent)
        } catch (e: Exception) {
            pendingInstall = false
            Toast.makeText(
                this,
                "افتح الإعدادات ← التطبيقات ← قياس الخاتم ← تثبيت تطبيقات غير معروفة ← سماح، وبعدها اضغط تحميل التحديث مرة ثانية.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openInstaller() {
        val file = File(File(cacheDir, "shared"), "RingSizer-update.apk")
        if (!file.exists()) {
            setUpdateStatus("ملف التحديث ما موجود، اضغط تحميل التحديث مرة ثانية.")
            downloadUpdateButton.visibility = View.VISIBLE
            return
        }
        try {
            val uri = Uri.parse("content://com.ringsizer.shareprovider/RingSizer-update.apk")
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "ما كدرت أفتح التثبيت: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/Ahmadeyad4/ring-sizer/releases/latest"
        private const val PREFS = "ring_sizer"
        private const val KEY_PX_PER_MM = "px_per_mm"
        private const val KEY_SAVED = "saved_measurements"
        /** Bank card short side in mm (card is 85.60 x 53.98 mm). */
        private const val CARD_SHORT_MM = 53.98
    }
}
