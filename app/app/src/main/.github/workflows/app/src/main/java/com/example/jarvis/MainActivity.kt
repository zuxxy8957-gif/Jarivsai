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

    private val model = "claude-haiku-5-5"

    private val system =
        "You are a friendly voice assistant for an Indian university student (5th semester; Maths, Physics, Chemistry). " +
        "Keep answers short (2-4 sentences) because they are spoken aloud. No markdown. " +
        "Reply as JSON only: {\"show\":\"answer in Hinglish (Roman script)\"," +
        "\"speak\":\"same answer in Devanagari Hindi so a Hindi voice reads it well; keep formulas and English technical terms in English\"}. " +
        "Output only the JSON object."

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).
