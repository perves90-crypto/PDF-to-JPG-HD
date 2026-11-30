package com.perves.pdftojpg.admin

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class AdminMainActivity : Activity() {
    private val bg = Color.rgb(8, 13, 24)
    private val panel = Color.rgb(19, 28, 45)
    private val gold = Color.rgb(222, 179, 83)
    private val muted = Color.rgb(157, 171, 194)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        showDashboard()
    }

    private fun showDashboard() {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
            setBackgroundColor(bg)
        }
        scroll.addView(root)
        setContentView(scroll)

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = rounded(panel, 22, gold, 2)
        }
        brand.addView(text("PDF TO JPG HD", 12, gold, true))
        brand.addView(text("ADMIN CONSOLE", 25, Color.WHITE, true))
        brand.addView(text("Premium subscription management", 13, muted))
        root.addView(brand)
        root.addView(space(22))

        root.addView(text("OVERVIEW", 12, gold, true))
        root.addView(space(8))
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stats.addView(statCard("TOTAL USERS", "—"), weight())
        stats.addView(spaceWidth(10))
        stats.addView(statCard("PENDING", "—"), weight())
        root.addView(stats)
        root.addView(space(10))
        val stats2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stats2.addView(statCard("ACTIVE", "—"), weight())
        stats2.addView(spaceWidth(10))
        stats2.addView(statCard("REVENUE", "—"), weight())
        root.addView(stats2)
        root.addView(space(22))

        root.addView(text("MANAGEMENT", 12, gold, true))
        root.addView(space(8))
        menuCard(root, "01", "Payment Requests", "Review transaction IDs and approve or reject payments")
        menuCard(root, "02", "Users", "Search accounts and view subscription history")
        menuCard(root, "03", "Subscriptions", "Activate, renew, extend, expire or revoke access")
        menuCard(root, "04", "Device Management", "Review registered devices and reset device slots")
        menuCard(root, "05", "Packages & Payment", "Manage package prices and payment instructions")
        menuCard(root, "06", "Reports & Settings", "Subscription summaries and administrator settings")

        root.addView(space(18))
        val notice = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(Color.rgb(43, 34, 19), 16, Color.rgb(111, 83, 37), 1)
        }
        notice.addView(text("BACKEND SETUP REQUIRED", 12, gold, true))
        notice.addView(text(
            "This is the first Admin App interface build. Live data, admin sign-in and approval actions remain locked until Firebase Authentication, Firestore security rules and trusted admin authorization are configured.",
            12, Color.rgb(229, 218, 194)
        ))
        root.addView(notice)
        root.addView(space(12))
        root.addView(text("Project: pdf-to-jpg-hd-premium", 11, muted))
        root.addView(text("Admin app • Version 1.0 • UI foundation", 11, muted))
    }

    private fun statCard(title: String, value: String): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rounded(panel, 16, Color.rgb(49, 62, 83), 1)
            addView(text(title, 10, muted, true))
            addView(text(value, 25, Color.WHITE, true))
            addView(text("Connect backend to load", 10, muted))
        }

    private fun menuCard(root: LinearLayout, number: String, title: String, detail: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rounded(panel, 16, Color.rgb(48, 62, 84), 1)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                Toast.makeText(this@AdminMainActivity, "This section will activate after secure Firebase setup.", Toast.LENGTH_SHORT).show()
            }
        }
        val badge = TextView(this).apply {
            text = number
            textSize = 13f
            setTextColor(gold)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(47, 39, 25), 12, Color.rgb(112, 86, 43), 1)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        }
        card.addView(badge)
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        copy.addView(text(title, 15, Color.WHITE, true))
        copy.addView(text(detail, 11, muted))
        card.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(text("›", 28, gold))
        root.addView(card)
        root.addView(space(9))
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun rounded(color: Int, radius: Int, stroke: Int, strokeWidth: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(strokeWidth), stroke)
        }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun spaceWidth(width: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(width), 1)
    }

    private fun weight() = LinearLayout.LayoutParams(0, -2, 1f)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
