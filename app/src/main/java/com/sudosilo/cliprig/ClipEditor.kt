package com.sudosilo.cliprig

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.common.audio.SpeedChangingAudioProcessor
import androidx.media3.effect.MatrixTransformation
import android.graphics.Matrix
import androidx.media3.effect.OverlayEffect
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class EditSpec(
    val source: Uri,
    val segments: List<Seg>,
    val rapid: Boolean,
    val caption: String,
    val hypes: List<String>,
    val title: String,
    val endText: String,
    val music: Uri?,
    val themeId: String,
    val intro: Boolean,
    val tagline: String = "",
    val popups: List<String> = emptyList(),
    val accent: Int = R_BLUE,
    val demo: Boolean = false
)

@UnstableApi
object ClipEditor {
    const val OUT_W = 1080
    const val OUT_H = 1920

    fun musicTracks(ctx: Context): List<Uri> = musicList(ctx).map { it.first }

    fun musicList(ctx: Context): List<Pair<Uri, String>> {
        val tree = Store.musicFolder
        if (tree.isEmpty()) return emptyList()
        return runCatching {
            val treeUri = Uri.parse(tree)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri, DocumentsContract.getTreeDocumentId(treeUri)
            )
            val list = mutableListOf<Pair<Uri, String>>()
            ctx.contentResolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val mime = c.getString(1) ?: ""
                    if (mime.startsWith("audio/")) {
                        list.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(0)) to
                            (c.getString(2) ?: "track").substringBeforeLast('.'))
                    }
                }
            }
            list.sortedBy { it.second.lowercase() }
        }.getOrDefault(emptyList())
    }

    private fun volume(v: Float): AudioProcessor {
        val p = ChannelMixingAudioProcessor()
        for (inCh in 1..2) p.putChannelMixingMatrix(ChannelMixingMatrix.create(inCh, 2).scaleBy(v))
        return p
    }

    private fun clipItem(src: Uri, from: Long, to: Long): MediaItem = MediaItem.Builder()
        .setUri(src)
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).setEndPositionMs(to).build()
        ).build()

    /** Width over height of a recording, turned the way it plays. */
    fun aspectOf(ctx: Context, src: Uri): Float {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, src)
            val w = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 0f
            val h = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 0f
            val rot = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (w <= 0f || h <= 0f) W / H else if (rot == 90 || rot == 270) h / w else w / h
        } catch (e: Exception) { W / H } finally { runCatching { r.release() } }
    }

    // BLUE PHONE EDIT: the loudness of the finished clip, from the song when there is one,
    // from the recording when the app's own sound plays.
    private fun levelsFor(ctx: Context, spec: EditSpec, parts: List<Pair<Seg, Int>>, total: Long, musicStart: Long): Levels {
        val bin = 40
        if (spec.music != null) return Levels(bin, Analyzer.levels(ctx, spec.music, musicStart, musicStart + total + bin, bin))
        val out = ArrayList<Float>()
        for ((seg, _) in parts) {
            val lv = Analyzer.levels(ctx, spec.source, seg.from, seg.to + bin, bin)
            val n = (seg.outMs / bin).toInt()
            for (i in 0 until n) out.add(lv.getOrElse((i * seg.speed).toInt()) { 0f })
        }
        return Levels(bin, out.toFloatArray())
    }

    private fun topCropFor(ctx: Context, src: Uri): androidx.media3.effect.Crop? {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, src)
            var w = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: return null
            var h = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: return null
            val rot = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            val target = OUT_W.toFloat() / OUT_H
            if (w <= 0f || h <= 0f || w / h >= target - 0.005f) return null
            val keep = (w / target) / h
            androidx.media3.effect.Crop(-1f, 1f, 1f - 2f * keep, 1f)
        } catch (e: Exception) { null } finally { runCatching { r.release() } }
    }

    fun plan(spec: EditSpec, theme: Theme, sourceDurMs: Long): List<Pair<Seg, Int>> {
        val intro = if (spec.intro) theme.introMs else 0L
        val out = mutableListOf<Pair<Seg, Int>>()
        if (!spec.rapid) {
            val seg = spec.segments.first()
            val lead = (intro * seg.speed).toLong()
            var s = seg.from - lead
            var e = seg.to
            if (s < 0) { e = minOf(sourceDurMs, e - s); s = 0 }
            out.add(Seg(s, e, seg.speed) to 0)
        } else {
            if (intro > 0) {
                val first = spec.segments.first()
                val s = maxOf(0L, first.from - intro)
                val e = if (first.from - s >= intro) first.from else minOf(sourceDurMs, s + intro)
                out.add(Seg(s, e, 1f) to -1)
            }
            spec.segments.forEachIndexed { i, r -> out.add(r to i) }
        }
        return out
    }

    private class ConstSpeed(private val v: Float) : androidx.media3.common.audio.SpeedProvider {
        override fun getSpeed(timeUs: Long) = v
        override fun getNextSpeedChangeTimeUs(timeUs: Long) = androidx.media3.common.C.TIME_UNSET
    }

    suspend fun render(ctx: Context, spec: EditSpec, out: File, onProgress: (Float) -> Unit = {}) {
        val theme = ThemeBook.byId(spec.themeId)
        val dur = Analyzer.durationMs(ctx, spec.source).takeIf { it > 0 } ?: Long.MAX_VALUE
        val parts = plan(spec, theme, dur)
        val total = parts.sumOf { it.first.outMs }
        val intro = if (spec.intro) theme.introMs else 0L
        val aspect = aspectOf(ctx, spec.source)
        val wide = aspect >= 1f
        val layout = if (wide || Store.framing == "Fit") Presentation.LAYOUT_SCALE_TO_FIT
        else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        // BLUE PHONE EDIT: phone recordings are taller than the clip, so filling used to cut the
        // top and bottom evenly. Top framing keeps the whole top of the game and trims only the bottom.
        val topCrop = if (Store.framing == "Top") topCropFor(ctx, spec.source) else null
        // BLUE PHONE EDIT: line the song up so its beat lands on the first cut.
        var musicStart = Store.musicStartSec * 1000L
        if (spec.music != null && spec.rapid && Store.beatCuts) musicStart = Beat.align(musicStart, intro, Beat.find(ctx, spec.music, musicStart))
        val levels = if (theme.wantsLevels || wide) levelsFor(ctx, spec, parts, total, musicStart) else null
        val gameVol = if (spec.music != null) Store.gameVolume / 100f else 1f

        val endAt = if (Store.titleCards && spec.endText.isNotBlank()) total - 2200 else total
        // BLUE PHONE EDIT: in an ad each pop up waits for the shout on its cut to clear, so they never pile up.
        val schedule = if (spec.rapid) {
            var at = 0L
            val slots = parts.mapNotNull { (seg, cut) -> val s = at; at += seg.outMs; if (cut >= 0 && seg.outMs >= 1900) (s + 780) to (seg.outMs - 900) else null }.filter { it.first + it.second <= endAt }
            spec.popups.take(slots.size).mapIndexed { i, t -> slots[(i * slots.size) / minOf(slots.size, spec.popups.size)].let { Popup(t, it.first, it.second) } }
        } else ThemeBook.popupSchedule(spec.popups, intro, total, Store.titleCards && spec.endText.isNotBlank(), if (spec.demo) 2800L else 2000L)
        var offset = 0L
        val items = parts.mapIndexed { index, (seg, cut) ->
            val info = ItemInfo(
                theme, offset, cut, spec.caption,
                if (cut >= 0 && spec.rapid) spec.hypes.getOrElse(cut) { "" } else "",
                total, intro, spec.rapid, spec.title, spec.endText, Store.titleCards, Store.captionStyle, seg.speed,
                spec.tagline, schedule, spec.accent, levels, if (wide) aspect else W / H
            )
            offset += seg.outMs
            val clock = ItemClock()
            val effects = mutableListOf<androidx.media3.common.Effect>()
            val audio = mutableListOf<AudioProcessor>()
            if (seg.speed != 1f) {
                effects.add(SpeedChangeEffect(seg.speed))
                audio.add(SpeedChangingAudioProcessor(ConstSpeed(seg.speed)))
            }
            effects.add(FrameDropEffect.createDefaultFrameDropEffect(30f))
            if (topCrop != null) effects.add(topCrop)
            effects.add(Presentation.createForWidthAndHeight(OUT_W, OUT_H, layout))
            effects.add(ThemeMatrix(info, clock))
            // BLUE PHONE EDIT: sideways recordings get a moving panel above and below instead of black bars.
            val layers = mutableListOf<androidx.media3.effect.TextureOverlay>()
            if (wide && theme != PedalTheme) layers.add(WideOverlay(info, clock))
            layers.add(ThemeOverlay(info, clock))
            effects.add(OverlayEffect(ImmutableList.copyOf(layers)))
            audio.add(volume(if (seg.speed >= 3f) 0f else gameVol))
            if (index == parts.lastIndex) audio.add(FadeOut(seg.outMs))
            EditedMediaItem.Builder(clipItem(spec.source, seg.from, seg.to))
                .setEffects(Effects(ImmutableList.copyOf(audio), ImmutableList.copyOf(effects)))
                .build()
        }

        val sequences = mutableListOf(EditedMediaItemSequence.Builder(items).build())
        if (spec.music != null) {
            val musicItem = MediaItem.Builder().setUri(spec.music)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setStartPositionMs(musicStart).build()
                ).build()
            val m = EditedMediaItem.Builder(musicItem)
                .setRemoveVideo(true)
                .setEffects(Effects(ImmutableList.of(volume(Store.musicVolume / 100f), FadeOut(total)), ImmutableList.of()))
                .build()
            sequences.add(EditedMediaItemSequence.Builder(m).setIsLooping(true).build())
        }
        val composition = Composition.Builder(sequences).build()

        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Unit> { cont ->
                val t = Transformer.Builder(ctx)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Unit)
                        }
                        override fun onError(
                            composition: Composition, exportResult: ExportResult, exportException: ExportException
                        ) {
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    .build()
                cont.invokeOnCancellation { runCatching { t.cancel() } }
                t.start(composition, out.absolutePath)
                val h = android.os.Handler(android.os.Looper.getMainLooper())
                val holder = androidx.media3.transformer.ProgressHolder()
                h.post(object : Runnable {
                    override fun run() {
                        if (!cont.isActive) return
                        if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                        h.postDelayed(this, 500)
                    }
                })
            }
        }
    }

    fun publish(ctx: Context, file: File, gameName: String): Uri? {
        val safe = gameName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "game" }
        val name = "2026-11-25-blue-cliprig-v1-$safe-${System.currentTimeMillis()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            // BLUE PHONE EDIT: each app gets its own folder, Movies/cliprig/<app name>.
            val folder = (AdKit.forName(gameName)?.name ?: gameName).replace(Regex("[^A-Za-z0-9 _.-]+"), " ").trim().ifEmpty { "Other" }.take(60)
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/cliprig/$folder")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val cr = ctx.contentResolver
        val uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        cr.openOutputStream(uri)?.use { os -> file.inputStream().use { it.copyTo(os) } }
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        cr.update(uri, values, null, null)
        file.delete()
        return uri
    }
}

class ItemClock {
    private var base = -1L
    @Synchronized fun rel(us: Long): Long { if (base < 0 || us < base) base = us; return (us - base) / 1000 }
}

data class ItemInfo(
    val theme: Theme,
    val offsetMs: Long,
    val cut: Int,
    val caption: String,
    val hype: String,
    val totalMs: Long,
    val introMs: Long,
    val rapid: Boolean,
    val title: String,
    val endText: String,
    val cards: Boolean,
    val captionStyle: String,
    val speed: Float = 1f,
    val tagline: String = "",
    val popups: List<Popup> = emptyList(),
    val accent: Int = R_BLUE,
    val levels: Levels? = null,
    val aspect: Float = W / H
) {
    // BLUE PHONE EDIT: with the intro off, themes still ran their opening animation over the
    // first seconds and hid the game. Skipping their clock past it shows gameplay from frame one.
    private val skip = if (introMs == 0L) 2500L else 0L

    fun frame(relMs: Long): Frame {
        val t = offsetMs + relMs
        val p = popups.firstOrNull { t >= it.startMs && t < it.startMs + it.durMs }
        return Frame(
            t + skip, totalMs + skip, introMs, cut, relMs, rapid, caption, hype, title, endText, cards, captionStyle, speed,
            tagline, p?.text ?: "", if (p != null) t - p.startMs else 0L, p?.durMs ?: 0L, accent, levels, t, aspect
        )
    }
}

@UnstableApi
class ThemeMatrix(private val info: ItemInfo, private val clock: ItemClock) : MatrixTransformation {
    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val r = info.theme.videoRect(info.frame(clock.rel(presentationTimeUs)))
        val m = Matrix()
        val sx = maxOf(0.002f, r.width() / W)
        val sy = maxOf(0.002f, r.height() / H)
        m.setScale(sx, sy)
        val cx = if (r.width() < 1) W / 2 else r.centerX()
        val cy = if (r.height() < 1) H / 2 else r.centerY()
        m.postTranslate(cx / W * 2 - 1, 1 - cy / H * 2)
        return m
    }
}

@UnstableApi
class ThemeOverlay(private val info: ItemInfo, private val clock: ItemClock) : BitmapOverlay() {
    private val bmp = Bitmap.createBitmap(W.toInt(), H.toInt(), Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bmp)
    private var lastKey = ""

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val f = info.frame(clock.rel(presentationTimeUs))
        val key = info.theme.key(f)
        if (key != lastKey) {
            lastKey = key
            bmp.eraseColor(0)
            info.theme.draw(canvas, f)
            if (f.speed > 1.01f && !f.inIntro && !f.inEnd) info.theme.speedBadge(canvas, f)
            if (f.popup.isNotBlank() && !f.inIntro && !f.inEnd) info.theme.drawPopup(canvas, f)
        }
        return bmp
    }
}

/** Fills the space above and below a sideways recording with the game's color and its live sound. */
@UnstableApi
class WideOverlay(private val info: ItemInfo, private val clock: ItemClock) : BitmapOverlay() {
    private val bmp = Bitmap.createBitmap(W.toInt() / 2, H.toInt() / 2, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bmp).apply { scale(0.5f, 0.5f) }
    private var last = -1L

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        StaticOverlaySettings.Builder().setScale(2f, 2f).build()

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val f = info.frame(clock.rel(presentationTimeUs))
        if (f.t / 33 == last) return bmp
        last = f.t / 33
        bmp.eraseColor(0)
        val r = info.theme.videoRect(f)
        if (r.width() < 10) return bmp
        val half = r.width() / f.aspect / 2
        paint(RectF(r.left, r.top, r.right, r.centerY() - half), f, true)
        paint(RectF(r.left, r.centerY() + half, r.right, r.bottom), f, false)
        return bmp
    }

    private fun paint(a: RectF, f: Frame, top: Boolean) {
        if (a.height() < 4) return
        canvas.drawRect(a, Fx.fill(R_BLUE_SOFT))
        val n = 36
        val step = a.width() / n
        val p = Fx.fill(f.accent)
        for (i in 0 until n) {
            val h = 10f + a.height() * 0.55f * f.levelAgo((n - 1 - i) * 45L)
            val x = a.left + i * step
            if (top) canvas.drawRect(x + 3, a.bottom - h, x + step - 3, a.bottom, p)
            else canvas.drawRect(x + 3, a.top, x + step - 3, a.top + h, p)
        }
    }
}
