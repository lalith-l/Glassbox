package com.example.glassboxidentity

import android.graphics.Color
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

class TeacherActivity : AppCompatActivity() {

    private lateinit var studentDataLog: TextView
    private val db = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_teacher)

        studentDataLog = findViewById(R.id.studentDataLog)

        startLiveFeed()
    }

    private fun startLiveFeed() {
        // Listen to the "DailyAttendance" collection in real-time
        db.collection("DailyAttendance")
            .orderBy("timestamp", Query.Direction.DESCENDING) // Show newest first
            .limit(20)
            .addSnapshotListener { snapshots, e ->
                if (e != null) {
                    studentDataLog.text = "> ERROR: ${e.message}"
                    studentDataLog.setTextColor(Color.RED)
                    return@addSnapshotListener
                }

                val logBuilder = StringBuilder()
                logBuilder.append("> NETWORK: SECURE\n")
                logBuilder.append("> SYNCING RECORDS...\n\n")

                for (doc in snapshots!!) {
                    val id = doc.getString("student_id") ?: "UNKNOWN"
                    val trust = doc.getLong("trust_score") ?: 0
                    val status = doc.getString("status") ?: "PENDING"

                    // FORMAT: Student_123 | TRUST: 100% | [VERIFIED]
                    logBuilder.append("ID: $id\n")
                    logBuilder.append("TRUST: $trust%  |  STATUS: $status\n")
                    logBuilder.append("--------------------------------\n")
                }

                studentDataLog.text = logBuilder.toString()
            }
    }
}