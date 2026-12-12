package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.R
import com.example.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Renders the user's MY EXP Profile Card as a clean PNG image, saves a copy to device
 * Pictures (zero storage permissions needed on Android 10+), and returns a FileProvider
 * URI ready for Android Sharesheet sharing.
 */
object ProfileCardExporter {

    data class ExportResult(
        val shareUri: Uri,
        val savedToGallery: Boolean
    )

    suspend fun saveAndPrepareShare(
        context: Context,
        profile: UserProfile,
        bannerPath: String?,
        totalCards: Int,
        isLightTheme: Boolean,
        accentColorInt: Int
    ): ExportResult? = withContext(Dispatchers.IO) {
        var cardBitmap: Bitmap? = null
        try {
            cardBitmap = renderProfileCardBitmap(
                context = context,
                profile = profile,
                bannerPath = bannerPath,
                totalCards = totalCards,
                isLightTheme = isLightTheme,
                accentColorInt = accentColorInt
            )

            // 1. Write PNG to cacheDir/shared_cards/ for FileProvider sharing
            val shareDir = File(context.cacheDir, "shared_cards").apply {
                if (!exists()) mkdirs()
            }
            val shareFile = File(shareDir, "my_exp_profile_card.png")
            FileOutputStream(shareFile).use { out ->
                cardBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }

            // 2. Save a copy to Gallery (MediaStore on Android 10+)
            val savedToGallery = saveCopyToPictures(context, cardBitmap)

            val shareUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                shareFile
            )
            ExportResult(shareUri = shareUri, savedToGallery = savedToGallery)
        } catch (_: Exception) {
            null
        } finally {
            cardBitmap?.recycle()
        }
    }

    private fun saveCopyToPictures(context: Context, bitmap: Bitmap): Boolean {
        val fileName = "MY_EXP_Profile_${System.currentTimeMillis()}.png"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MY EXP")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    out.flush()
                } ?: return false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } catch (_: Exception) {
                false
            }
        } else {
            runCatching {
                val picturesDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                    ?: return false
                val targetDir = File(picturesDir, "MY EXP").apply { if (!exists()) mkdirs() }
                val outFile = File(targetDir, fileName)
                FileOutputStream(outFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    out.flush()
                }
                true
            }.getOrDefault(false)
        }
    }

    private fun renderProfileCardBitmap(
        context: Context,
        profile: UserProfile,
        bannerPath: String?,
        totalCards: Int,
        isLightTheme: Boolean,
        accentColorInt: Int
    ): Bitmap {
        val width = 1080
        val height = 980
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val outerBg = if (isLightTheme) Color.parseColor("#EEF1F6") else Color.parseColor("#08090D")
        val cardBg = if (isLightTheme) Color.parseColor("#FFFFFF") else Color.parseColor("#14151B")
        val primaryText = if (isLightTheme) Color.parseColor("#111318") else Color.parseColor("#F5F7FA")
        val secondaryText = if (isLightTheme) Color.parseColor("#5C6473") else Color.parseColor("#9DA5B4")
        val pillBg = if (isLightTheme) Color.parseColor("#111318") else accentColorInt
        val pillText = if (isLightTheme) Color.parseColor("#FFFFFF") else Color.parseColor("#0B0C10")

        // Backdrop
        canvas.drawColor(outerBg)

        // Card container
        val cardMargin = 48f
        val cardRect = RectF(cardMargin, cardMargin, width - cardMargin, height - cardMargin)
        val cardRadius = 64f
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardPaint)

        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = if (isLightTheme) Color.parseColor("#16000000") else Color.parseColor("#33FFFFFF")
        }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardBorderPaint)

        // Banner area
        val innerPad = 42f
        val bannerRect = RectF(
            cardRect.left + innerPad,
            cardRect.top + innerPad,
            cardRect.right - innerPad,
            cardRect.top + innerPad + 420f
        )
        val bannerRadius = 44f
        val bannerClip = Path().apply {
            addRoundRect(bannerRect, bannerRadius, bannerRadius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(bannerClip)

        val bannerBmp = bannerPath?.takeIf { File(it).exists() }?.let {
            runCatching { BitmapFactory.decodeFile(it) }.getOrNull()
        }
        if (bannerBmp != null) {
            drawCenterCropBitmap(canvas, bannerBmp, bannerRect)
            bannerBmp.recycle()
        } else {
            val defaultGifBmp = runCatching {
                context.resources.openRawResource(R.raw.default_profile_banner).use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
            if (defaultGifBmp != null) {
                drawCenterCropBitmap(canvas, defaultGifBmp, bannerRect)
                defaultGifBmp.recycle()
            } else {
                drawDefaultWarpBanner(canvas, bannerRect)
            }
        }
        canvas.restore()

        // Avatar circle overlapping bottom-left of banner
        val avatarDiameter = 236f
        val avatarRadius = avatarDiameter * 0.5f
        val avatarCenterX = bannerRect.left + 44f + avatarRadius
        val avatarCenterY = bannerRect.bottom

        // Outer ring matching card bg
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
        canvas.drawCircle(avatarCenterX, avatarCenterY, avatarRadius + 14f, ringPaint)

        // Avatar content
        val avatarRect = RectF(
            avatarCenterX - avatarRadius,
            avatarCenterY - avatarRadius,
            avatarCenterX + avatarRadius,
            avatarCenterY + avatarRadius
        )
        val avatarClip = Path().apply { addCircle(avatarCenterX, avatarCenterY, avatarRadius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(avatarClip)

        val avatarBmp = profile.avatarPath?.takeIf { File(it).exists() }?.let {
            runCatching { BitmapFactory.decodeFile(it) }.getOrNull()
        }
        if (avatarBmp != null) {
            drawCenterCropBitmap(canvas, avatarBmp, avatarRect)
            avatarBmp.recycle()
        } else {
            val fallbackBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLightTheme) Color.parseColor("#E6EAF2") else Color.parseColor("#232530")
            }
            canvas.drawCircle(avatarCenterX, avatarCenterY, avatarRadius, fallbackBgPaint)
            val initialsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColorInt
                textSize = 86f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val fm = initialsPaint.fontMetrics
            val textY = avatarCenterY - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(profile.initials, avatarCenterX, textY, initialsPaint)
        }
        canvas.restore()

        // Cards Count Pill (right side aligned below banner)
        val countLabel = if (totalCards == 1) "1 Card" else "$totalCards Cards"
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pillText
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pillTextWidth = pillTextPaint.measureText(countLabel)
        val pillHeight = 84f
        val pillWidth = (pillTextWidth + 72f).coerceAtLeast(210f)
        val pillRight = bannerRect.right
        val pillLeft = pillRight - pillWidth
        val pillTop = avatarCenterY + avatarRadius + 44f
        val pillRect = RectF(pillLeft, pillTop, pillRight, pillTop + pillHeight)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pillBg }
        canvas.drawRoundRect(pillRect, pillHeight * 0.5f, pillHeight * 0.5f, pillPaint)

        val pillFm = pillTextPaint.fontMetrics
        val pillTextY = pillRect.centerY() - (pillFm.ascent + pillFm.descent) * 0.5f
        pillTextPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(countLabel, pillRect.centerX(), pillTextY, pillTextPaint)

        // User Name & Handle (left side below avatar)
        val nameLeft = avatarRect.left
        val maxNameWidth = (pillLeft - nameLeft - 28f).coerceAtLeast(280f)
        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryText
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val displayName = profile.fullName.ifBlank { "MY EXP" }
        val ellipsizedName = TextUtils.ellipsize(
            displayName,
            namePaint,
            maxNameWidth,
            TextUtils.TruncateAt.END
        ).toString()
        val nameBaselineY = pillTop + 42f
        canvas.drawText(ellipsizedName, nameLeft, nameBaselineY, namePaint)

        val handlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryText
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val ellipsizedHandle = TextUtils.ellipsize(
            profile.handle,
            handlePaint,
            maxNameWidth,
            TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(ellipsizedHandle, nameLeft, nameBaselineY + 52f, handlePaint)

        // Subtle MY EXP brand watermark at card bottom
        val footerY = cardRect.bottom - 52f
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLightTheme) Color.parseColor("#18000000") else Color.parseColor("#24FFFFFF")
            strokeWidth = 2f
        }
        canvas.drawLine(bannerRect.left, footerY - 54f, bannerRect.right, footerY - 54f, dividerPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryText
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        canvas.drawText("MY EXP", bannerRect.left, footerY, brandPaint)

        return bitmap
    }

    private fun drawCenterCropBitmap(canvas: Canvas, src: Bitmap, dest: RectF) {
        val srcW = src.width.toFloat().coerceAtLeast(1f)
        val srcH = src.height.toFloat().coerceAtLeast(1f)
        val dstW = dest.width().coerceAtLeast(1f)
        val dstH = dest.height().coerceAtLeast(1f)
        val scale = maxOf(dstW / srcW, dstH / srcH)
        val cropW = dstW / scale
        val cropH = dstH / scale
        val left = ((srcW - cropW) * 0.5f).toInt().coerceIn(0, src.width - 1)
        val top = ((srcH - cropH) * 0.5f).toInt().coerceIn(0, src.height - 1)
        val right = (left + cropW).toInt().coerceIn(left + 1, src.width)
        val bottom = (top + cropH).toInt().coerceIn(top + 1, src.height)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, Rect(left, top, right, bottom), dest, paint)
    }

    private fun drawDefaultWarpBanner(canvas: Canvas, bannerRect: RectF) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#06070A")
        }
        canvas.drawRect(bannerRect, bgPaint)

        val cx = bannerRect.centerX()
        val cy = bannerRect.top + bannerRect.height() * 0.48f
        val maxRadius = hypot(bannerRect.width() * 0.5f, bannerRect.height() * 0.52f) * 1.08f
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
        }

        for (idx in 0 until 150) {
            val h1 = ((idx * 2654435761L) ushr 16) and 0xFFFF
            val h2 = (((idx + 37) * 2246822519L) ushr 16) and 0xFFFF
            val angle = (h1 / 65535f) * 2f * PI.toFloat()
            val t = (h2 / 65535f)
            val depth = t * t
            val innerR = maxRadius * (0.04f + depth * 0.84f)
            val streakLen = maxRadius * (0.045f + depth * 0.16f)
            val outerR = (innerR + streakLen).coerceAtMost(maxRadius)
            val cosA = cos(angle)
            val sinA = sin(angle)
            val alpha = ((0.35f + ((h1 % 100) / 100f) * 0.58f) * (0.30f + 0.70f * t) * 255f)
                .toInt()
                .coerceIn(24, 240)
            rayPaint.color = Color.argb(alpha, 246, 248, 252)
            rayPaint.strokeWidth = (2.4f + (h2 % 100) / 100f * 2.8f) * (0.65f + 0.55f * t)
            canvas.drawLine(
                cx + cosA * innerR,
                cy + sinA * innerR,
                cx + cosA * outerR,
                cy + sinA * outerR,
                rayPaint
            )
        }
    }
}
