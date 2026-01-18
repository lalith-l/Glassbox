package com.example.glassboxidentity

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QueryDocumentSnapshot // <--- THIS FIXES THE DOC ERROR

class Teacher_Activity : AppCompatActivity() {

    private lateinit var cardContainer: LinearLayout
    private val db = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_teacher)

        cardContainer = findViewById(R.id.cardContainer)
        startLiveFeed()
    }

    private fun startLiveFeed() {
        db.collection("DailyAttendance")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(10)
            .addSnapshotListener { snapshots, e ->
                if (e != null) return@addSnapshotListener

                // CLEAR OLD CARDS
                cardContainer.removeAllViews()

                // BUILD NEW CARDS
                // "doc" is created here in this loop
                for (doc in snapshots!!) {

                    // --- 1. GET DATA (doc works here because we are inside the loop) ---
                    val id = doc.getString("student_id") ?: "UNKNOWN"
                    val trust = doc.getLong("trust_score") ?: 0
                    val mag = doc.getString("telemetry_mag") ?: "--"
                    val face = doc.getString("telemetry_face") ?: "--"

                    // GET NETWORK STATUS
                    val net = doc.getString("telemetry_net") ?: "Checking..."

                    val time = java.text.SimpleDateFormat("HH:mm:ss").format(doc.getLong("timestamp") ?: 0)

                    // --- 2. CREATE CARD ---
                    addStudentCard(id, trust.toInt(), mag, face, net, time)
                }
            }
    }

    private fun addStudentCard(id: String, trust: Int, mag: String, face: String, net: String, time: String) {
        // --- 1. THE CARD BOX ---
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = ContextCompat.getDrawable(this, R.drawable.bg_glass_panel)
        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.setMargins(0, 0, 0, 24)
        card.layoutParams = params
        card.padding = 30

        // --- 2. HEADER ROW ---
        val headerRow = LinearLayout(this)
        headerRow.orientation = LinearLayout.HORIZONTAL

        val idText = TextView(this)
        idText.text = "$id  [$time]"
        idText.setTextColor(Color.WHITE)
        idText.textSize = 16f
        idText.setTypeface(null, Typeface.BOLD)
        idText.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        val trustText = TextView(this)
        trustText.text = "$trust%"
        trustText.textSize = 18f
        trustText.setTypeface(null, Typeface.BOLD)
        if (trust > 80) trustText.setTextColor(Color.GREEN) else trustText.setTextColor(Color.RED)

        headerRow.addView(idText)
        headerRow.addView(trustText)
        card.addView(headerRow)

        // --- 3. SEPARATOR ---
        val line = TextView(this)
        line.height = 2
        line.setBackgroundColor(Color.DKGRAY)
        val lineParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2)
        lineParams.setMargins(0, 15, 0, 15)
        card.addView(line, lineParams)

        // --- 4. DETAILS ROW (The part you wanted) ---
        val detailsText = TextView(this)

        // This puts your new icons and data into the text
        detailsText.text = "👁 FACE: $face   🧲 MAG: $mag   📡 NET: $net"

        detailsText.setTextColor(Color.parseColor("#AAAAAA"))
        detailsText.typeface = Typeface.MONOSPACE
        detailsText.textSize = 12f

        card.addView(detailsText)

        // Add to container
        cardContainer.addView(card)
    }
}

// Helper for padding
private var LinearLayout.padding: Int
    get() = paddingLeft
    set(value) = setPadding(value, value, value, value)