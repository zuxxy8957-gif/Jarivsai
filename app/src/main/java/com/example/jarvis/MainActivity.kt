package com.example.jarvis

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private var recognizer: SpeechRecognizer? = null
    private lateinit var logView: TextView
    private lateinit var status: TextView
    private lateinit var keyBox: LinearLayout
    private val history = JSONArray()
    private val prefs by lazy { getSharedPreferences("p", MODE_PRIVATE) }

    private val model = "gemini-flash-latest"

    private val system =
        "You are a friendly voice assistant for an Indian university student (5th semester; Maths, Physics, Chemistry). " +
        "Keep answers short (2-4 sentences) because they are spoken aloud. No markdown. " +
        "Reply as JSON only: {\"show\":\"answer in Hinglish (Roman script)\"," +
        "\"speak\":\"same answer in Devanagari Hindi so a Hindi voice reads it well; keep formulas and English technical terms in English\"}. " +
        "Output only the JSON object."

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(40), dp(16), dp(16))
        }
        keyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val keyInput = EditText(this).apply { hint = "Gemini API key (AIza...)"; setSingleLine() }
        val keySave = Button(this).apply { text = "Key save karo" }
        keySave.setOnClickListener {
            val k = keyInput.text.toString().trim()
            if (k.isNotEmpty()) {
                prefs.edit().putString("key", k).apply()
                keyInput.setText("")
                refreshKeyBox()
                status.text = "Key save ho gayi. Mic dabao."
            }
        }
        keyBox.addView(keyInput); keyBox.addView(keySave)

        logView = TextView(this).apply { textSize = 16f }
        val scroll = ScrollView(this).apply { addView(logView) }
        status = TextView(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
        val mic = Button(this).apply { text = "🎤 Bolo"; textSize = 20f }
        mic.setOnClickListener { startListening() }

        root.addView(keyBox)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(status)
        root.addView(mic, LinearLayout.LayoutParams(-1, dp(64)))
        setContentView(root)

        refreshKeyBox()
        tts = TextToSpeech(this, this)
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(listener)
        } else status.text = "Is phone par speech recognition available nahi hai."
        handleIntent(intent)
    }

    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); handleIntent(i) }

    private fun handleIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_ASSIST) startListening()
    }

    private fun refreshKeyBox() {
        keyBox.visibility = if (prefs.getString("key", "").isNullOrEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    override fun onInit(s: Int) {
        if (s == TextToSpeech.SUCCESS) tts.language = Locale("hi", "IN")
    }

    private fun startListening() {
        if (prefs.getString("key", "").isNullOrEmpty()) { status.text = "Pehle API key save karo."; return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1); return
        }
        tts.stop()
        val it = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
        }
        recognizer?.startListening(it)
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(rc, p, g)
        if (g.isNotEmpty() && g[0] == PackageManager.PERMISSION_GRANTED) startListening()
        else status.text = "Mic ki permission chahiye."
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) { status.text = "Sun raha hoon…" }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(e: Int) { status.text = "Awaaz samajh nahi aayi. Dubara try karo." }
        override fun onPartialResults(p: Bundle?) {}
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onResults(r: Bundle?) {
            val q = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!q.isNullOrBlank()) ask(q)
        }
    }

    private fun ask(q: String) {
        logView.append("\nTum: $q\n")
        status.text = "Soch raha hoon…"
        history.put(JSONObject().put("role", "user").put("content", q))
        Thread {
            try {
                val (show, say) = callApi()
                history.put(JSONObject().put("role", "assistant").put("content", show))
                while (history.length() > 8) { history.remove(0); history.remove(0) }
                runOnUiThread {
                    logView.append("AI: $show\n")
                    status.text = ""
                    tts.language = Locale("hi", "IN")
                    tts.speak(say, TextToSpeech.QUEUE_FLUSH, null, "u")
                }
            } catch (e: Exception) {
                history.remove(history.length() - 1)
                runOnUiThread { status.text = e.message ?: "Error aaya. Dubara try karo." }
            }
        }.start()
    }

    private fun callApi(): Pair<String, String> {
        val contents = JSONArray()
        for (i in 0 until history.length()) {
            val h = history.getJSONObject(i)
            val r = if (h.getString("role") == "user") "user" else "model"
            contents.put(JSONObject().put("role", r).put("parts",
                JSONArray().put(JSONObject().put("text", h.getString("content")))))
        }
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
            .openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.setRequestProperty("content-type", "application/json")
        c.setRequestProperty("x-goog-api-key", prefs.getString("key", ""))
        c.doOutput = true
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val txt = (if (code < 400) c.inputStream else c.errorStream).bufferedReader().readText()
        if (code == 400 || code == 403) throw Exception("Key galat hai ya access nahi mila ($code).")
        if (code == 429) throw Exception("Free limit khatam ya free tier band hai (429). Thodi der baad try karo.")
        if (code >= 400) throw Exception("API error $code")
        var t = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
        t = t.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return try {
            val j = JSONObject(t)
            val show = j.getString("show")
            Pair(show, j.optString("speak", show))
        } catch (e: Exception) { Pair(t, t) }
    }

    override fun onDestroy() {
        recognizer?.destroy(); tts.shutdown(); super.onDestroy()
    }
}
