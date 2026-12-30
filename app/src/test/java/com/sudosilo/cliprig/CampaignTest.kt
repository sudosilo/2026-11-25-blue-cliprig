package com.sudosilo.cliprig

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

// PURPLE PHONE EDIT: the campaign calendar, from an old install through a new campaign to the published file.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class CampaignTest {
    private val out = File(System.getProperty("cliprig.out") ?: "build/theme-shots").apply { mkdirs() }

    private fun all(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } } ?: emptyList())

    private fun shot(v: View, name: String, h: Int) {
        v.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 800, h)
        val b = Bitmap.createBitmap(800, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b).apply { drawColor(Color.WHITE) })
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun calendar() {
        val act = Robolectric.buildActivity(AppCompatActivity::class.java).also { it.get().setTheme(R.style.Theme_Cliprig) }.setup().get()
        Store.adsJson = """{"ads":[{"id":"topo-wars","name":"Topo Wars","url":"https://topo-wars.vercel.app"},{"id":"kit-edmia","name":"EDMIA","tagline":"mine","url":"https://sudosilo.itch.io/edmia"}]}"""
        Store.campaignsJson = ""
        val screen = AdsScreen(act)
        val view = screen.build()
        act.setContentView(view)
        screen.refresh()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val ads = AdBook.ads(act)
        assertEquals("the two old ads stay and the house ads join", 13, ads.size)
        assertEquals("mine", ads.first { it.id == "kit-edmia" }.tagline)
        assertEquals(4, ads.first { it.id == "kit-edmia" }.links.size)
        assertEquals(12, AdBook.campaigns(act).single().ads.size)
        shot(view, "calendar", 2600)

        CampaignPanel(act) {}.also { it.build(); it.refresh() }.edit(Campaign(start = "2027-01-04", end = "2027-01-10", ads = mutableListOf("topo-wars")), true)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val dlg = ShadowDialog.getLatestDialog() as AlertDialog
        all(dlg.window!!.decorView).filterIsInstance<EditText>().first().setText("Topo Wars launch week")
        shot(dlg.window!!.decorView, "editor", 1800)
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val camps = AdBook.campaigns(act)
        assertEquals(2, camps.size)
        val c = camps.last()
        assertEquals("Topo Wars launch week", c.name)
        assertTrue(c.runsOn("2027-01-04") && c.runsOn("2027-01-10"))
        assertFalse(c.runsOn("2027-01-03") || c.runsOn("2027-01-11"))

        val text = AdBook.fileText(AdBook.ads(act))
        File(out, "published.json").writeText(text)
        assertEquals(2, AdBook.parseCampaigns(text).size)
        assertEquals(13, AdBook.parse(text).size)
        screen.refresh()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        shot(view, "calendar-two", 2600)
    }
}
