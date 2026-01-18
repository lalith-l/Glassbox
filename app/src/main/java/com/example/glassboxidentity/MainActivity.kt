package com.example.glassboxidentity

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import java.lang.Math.max

class MainActivity : AppCompatActivity(), SensorEventListener {

    // =================================================================
    // ⚠️ PASTE YOUR GOOGLE SCRIPT WEB APP URL BELOW
    // =================================================================
    private val GOOGLE_SHEET_URL = "https://script.google.com/macros/s/AKfycbxsLJggtDJYHWDhwvxBmdPYkzTLuUmVJm3jc7vREKrNA-xcN-rrkgZCk9zjKBBlpAPkKg/exec"
    // =================================================================

    // UI Variables
    private lateinit var networkStatus: TextView
    private lateinit var magneticText: TextView
    private lateinit var bioText: TextView
    private lateinit var systemLog: TextView
    private lateinit var corePulse: View
    private lateinit var vibeChart: LineChart
    private lateinit var teacherBtn: Button
    private lateinit var viewFinder: PreviewView
    private lateinit var graphicOverlay: GraphicOverlay
    private lateinit var versionText: TextView

    // Sensors
    private lateinit var sensorManager: SensorManager
    private var magnetometer: Sensor? = null
    private var accelerometer: Sensor? = null
    private val vibrationEntries = ArrayList<Entry>()
    private var timeIndex = 0f
    private var teacherSignalTime: Long = 0
    private var developerTapCount = 0

    // Identity
    private var studentID = "UNREGISTERED"
    private lateinit var prefs: SharedPreferences

    // Bio & Camera
    private val noseYHistory = ArrayList<Float>()
    private var breathingVariance = 0.0
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 1. Bind UI Elements
        networkStatus = findViewById(R.id.networkStatus)
        magneticText = findViewById(R.id.magneticText)
        bioText = findViewById(R.id.bioText)
        systemLog = findViewById(R.id.systemLog)
        corePulse = findViewById(R.id.corePulse)
        vibeChart = findViewById(R.id.vibeChart)
        teacherBtn = findViewById(R.id.teacherBtn)
        viewFinder = findViewById(R.id.viewFinder)
        graphicOverlay = findViewById(R.id.graphicOverlay)
        versionText = findViewById(R.id.versionText)

        // 2. Initialize Identity & Sensors
        prefs = getSharedPreferences("GlassBoxPrefs", MODE_PRIVATE)
        checkIdentity()
        setupChart()
        setupSensors()
        startBreathingAnimation()

        // 3. ADMIN ACCESS (Restored the Teacher Link)
        versionText.setOnClickListener {
            developerTapCount++
            if (developerTapCount == 7) {
                showAdminPanel() // <--- THIS OPENS THE TEACHER DASHBOARD
                developerTapCount = 0
            }
        }

        // 4. Sync Button
        teacherBtn.setOnClickListener {
            teacherSignalTime = System.currentTimeMillis()
            systemLog.text = "> SYNC SIGNAL SENT..."
            systemLog.setTextColor(Color.CYAN)
        }

        // 5. Start Camera
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 10)
        }
        checkNetworkLoop()
    }

    // --- IDENTITY LOGIC ---
    private fun checkIdentity() {
        val savedID = prefs.getString("studentID", null)
        if (savedID != null) {
            studentID = savedID
            versionText.text = "GLASS BOX // $studentID"
        } else {
            showFirstTimeSetup()
        }
    }

    private fun showFirstTimeSetup() {
        val input = EditText(this)
        input.hint = "E.g. Student_01"
        AlertDialog.Builder(this)
            .setTitle("⚠️ DEVICE NOT REGISTERED")
            .setMessage("Enter your Roll Number:")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("REGISTER") { _, _ ->
                val id = input.text.toString()
                if (id.isNotEmpty()) {
                    prefs.edit().putString("studentID", id).apply()
                    studentID = id
                    versionText.text = "GLASS BOX // $studentID"
                } else checkIdentity()
            }
            .show()
    }

    // --- SENSOR LOGIC ---
    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return

        // Magnetometer
        if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            val strength = sqrt((event.values[0]*event.values[0]) + (event.values[1]*event.values[1]) + (event.values[2]*event.values[2]))
            magneticText.text = "MAG: ${strength.toInt()} µT"
            if (strength > 60.0) {
                corePulse.background.setTint(Color.RED); magneticText.setTextColor(Color.RED)
            } else {
                corePulse.background.setTint(Color.GREEN); magneticText.setTextColor(Color.GREEN)
            }
        }

        // Accelerometer (The Trigger)
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val z = event.values[2]
            updateGraph(z)

            // Trigger Condition: Knock + Sync Button Pressed within 3 seconds
            if ((z > 13 || z < 7) && (System.currentTimeMillis() - teacherSignalTime < 3000)) {
                if (studentID == "UNREGISTERED") return

                // Prepare Telemetry Data
                val magScore = if (magneticText.currentTextColor == Color.GREEN) 100 else 50
                val bioScore = if (bioText.text.contains("ALIVE")) 100 else 0
                val totalTrust = (magScore + bioScore) / 2

                val currentMag = magneticText.text.toString().replace("MAG: ", "")
                val currentBio = if (bioText.text.contains("LIVENESS:")) bioText.text.toString().split("\n")[0].replace("LIVENESS: ", "") else "WAITING"

                // UPLOAD TO GOOGLE SHEETS
                sendToGoogleSheets(studentID, totalTrust, "Mag: $currentMag | Face: $currentBio")
            }
        }
    }

    // --- GOOGLE SHEETS UPLOAD ---
    private fun sendToGoogleSheets(id: String, trust: Int, telemetry: String) {
        systemLog.text = "> UPLOADING TO SHEETS..."

        Thread {
            try {
                // Create JSON payload
                val json = "{\"student_id\":\"$id\", \"trust_score\":\"$trust\", \"telemetry\":\"$telemetry\"}"

                // Open Connection
                val url = URL(GOOGLE_SHEET_URL)
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")

                // Send Data
                val writer = OutputStreamWriter(conn.outputStream)
                writer.write(json)
                writer.flush()

                // Read Response
                val responseCode = conn.responseCode
                val responseText = conn.inputStream.bufferedReader().readText()

                // Update UI based on Response
                runOnUiThread {
                    if (responseCode == 200) {
                        if (responseText.contains("DUPLICATE")) {
                            systemLog.text = ">> ERROR: ALREADY MARKED TODAY!"
                            systemLog.setTextColor(Color.RED)
                            Toast.makeText(this, "Attendance Already Marked!", Toast.LENGTH_LONG).show()
                        } else {
                            systemLog.text = ">> SUCCESS! SHEET UPDATED ✅"
                            systemLog.setTextColor(Color.GREEN)
                        }
                    } else {
                        systemLog.text = ">> SERVER ERROR: $responseCode"
                        systemLog.setTextColor(Color.RED)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    systemLog.text = ">> NETWORK FAILED"
                    systemLog.setTextColor(Color.RED)
                }
            }
        }.start()
    }

    // --- ADMIN PANEL (The Missing Link) ---
    private fun showAdminPanel() {
        val input = EditText(this)
        input.hint = "Enter Principal Code"
        AlertDialog.Builder(this)
            .setTitle("🔒 SECURITY OVERRIDE")
            .setMessage("Authentication Required")
            .setView(input)
            .setPositiveButton("UNLOCK") { _, _ ->
                if (input.text.toString() == "XJ9") {
                    Toast.makeText(this, "ACCESS GRANTED", Toast.LENGTH_LONG).show()
                    // Opens the Teacher Activity
                    startActivity(Intent(this, Teacher_Activity::class.java))
                } else {
                    Toast.makeText(this, "ACCESS DENIED", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("CANCEL", null).show()
    }

    // --- CAMERA & AI SETUP ---
    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(viewFinder.surfaceProvider) }
            val faceDetectorOptions = FaceDetectorOptions.Builder().setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL).setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build()
            val faceDetector = FaceDetection.getClient(faceDetectorOptions)
            val imageAnalyzer = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build().also {
                it.setAnalyzer(cameraExecutor) { imageProxy ->
                    val image = InputImage.fromMediaImage(imageProxy.image!!, imageProxy.imageInfo.rotationDegrees)
                    faceDetector.process(image).addOnSuccessListener { faces ->
                        val scaleX = viewFinder.width.toFloat() / image.width.toFloat()
                        val scaleY = viewFinder.height.toFloat() / image.height.toFloat()
                        graphicOverlay.scaleFactor = max(scaleX, scaleY)
                        graphicOverlay.setFaces(faces)
                        if (faces.isNotEmpty()) analyzeBioMetrics(faces[0])
                    }.addOnCompleteListener { imageProxy.close() }
                }
            }
            try { cameraProvider.unbindAll(); cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, imageAnalyzer) } catch (exc: Exception) {}
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeBioMetrics(face: Face) {
        val upperLip = face.getContour(FaceContour.UPPER_LIP_BOTTOM)?.points
        val lowerLip = face.getContour(FaceContour.LOWER_LIP_TOP)?.points
        val noseBridge = face.getContour(FaceContour.NOSE_BRIDGE)?.points
        if (upperLip != null && lowerLip != null && noseBridge != null && noseBridge.isNotEmpty()) {
            val mouthHeight = abs(upperLip.map { it.y }.average() - lowerLip.map { it.y }.average())
            val mouthState = if (mouthHeight > 20) "OPEN (O)" else "CLOSED (M)"
            noseYHistory.add(noseBridge.last().y)
            if (noseYHistory.size > 30) noseYHistory.removeAt(0)
            if (noseYHistory.size >= 10) {
                val mean = noseYHistory.average()
                breathingVariance = sqrt(noseYHistory.sumOf { (it - mean).pow(2) } / noseYHistory.size)
            }
            runOnUiThread {
                val livenessStatus = if (breathingVariance > 0.5) "ALIVE" else "STILL"
                bioText.text = "LIVENESS: $livenessStatus\nMOUTH: $mouthState\nVAR: ${"%.2f".format(breathingVariance)}"
                bioText.setTextColor(if (breathingVariance > 0.5) Color.CYAN else Color.YELLOW)
            }
        }
    }

    private fun updateGraph(value: Float) {
        vibrationEntries.add(Entry(timeIndex, value))
        timeIndex += 1f
        if (vibrationEntries.size > 50) vibrationEntries.removeAt(0)
        val dataSet = LineDataSet(vibrationEntries, "Vibration")
        dataSet.color = Color.CYAN; dataSet.lineWidth = 2f; dataSet.setDrawCircles(false); dataSet.setDrawValues(false)
        vibeChart.data = LineData(dataSet); vibeChart.invalidate()
    }
    private fun setupSensors() {
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }
    private fun setupChart() { vibeChart.setTouchEnabled(false); vibeChart.setDrawGridBackground(false); vibeChart.description.isEnabled = false; vibeChart.legend.isEnabled = false; vibeChart.axisLeft.textColor = Color.DKGRAY; vibeChart.axisRight.isEnabled = false; vibeChart.xAxis.isEnabled = false }
    private fun startBreathingAnimation() { val scaleDown = ObjectAnimator.ofPropertyValuesHolder(corePulse, PropertyValuesHolder.ofFloat("scaleX", 1.2f), PropertyValuesHolder.ofFloat("scaleY", 1.2f)); scaleDown.duration = 1000; scaleDown.repeatCount = ObjectAnimator.INFINITE; scaleDown.repeatMode = ObjectAnimator.REVERSE; scaleDown.start() }
    private fun checkNetworkLoop() { handler.postDelayed({ if (isInternetAvailable()) { networkStatus.text = "CLOUD LINK: ESTABLISHED"; networkStatus.setTextColor(Color.GREEN); networkStatus.setBackgroundColor(Color.parseColor("#99000000")) } else { networkStatus.text = "⚠️ CLOUD LOST -> MESH MODE ACTIVE"; networkStatus.setTextColor(Color.CYAN); networkStatus.setBackgroundColor(Color.parseColor("#990000AA")) }; checkNetworkLoop() }, 1000) }
    private fun isInternetAvailable(): Boolean { val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager; val network = connectivityManager.activeNetwork ?: return false; val activeNetwork = connectivityManager.getNetworkCapabilities(network) ?: return false; return activeNetwork.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || activeNetwork.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) }
    override fun onResume() { super.onResume(); magnetometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }; accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } }
    override fun onPause() { super.onPause(); sensorManager.unregisterListener(this) }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}