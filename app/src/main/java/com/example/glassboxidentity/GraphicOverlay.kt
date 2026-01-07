package com.example.glassboxidentity

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour

class GraphicOverlay(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val lock = Any()
    private var faces: List<Face> = ArrayList()
    private val paint = Paint()

    // Scale factor
    var scaleFactor = 1.0f

    init {
        paint.color = Color.CYAN
        paint.style = Paint.Style.FILL
        paint.strokeWidth = 4f
    }

    fun setFaces(faceList: List<Face>) {
        synchronized(lock) {
            faces = faceList
        }
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        synchronized(lock) {
            for (face in faces) {
                val allContours = face.allContours
                for (contour in allContours) {
                    for (point in contour.points) {
                        // Mirror X for selfie camera
                        val x = width - (point.x * scaleFactor)
                        val y = point.y * scaleFactor
                        canvas.drawCircle(x, y, 4f, paint)
                    }
                }
            }
        }
    }
}