package app.vaniala.achievements.android

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.graphics.drawable.BitmapDrawable
import androidx.core.content.FileProvider
import app.vaniala.achievements.Achievement
import app.vaniala.achievements.Store
import coil.ImageLoader
import coil.request.ImageRequest
import java.io.File

private const val SIDE = 1080

/** Desenha o cartão numa imagem quadrada e abre o compartilhar do sistema. */
fun shareCard(context: Context, title: String, lines: List<String>, icon: Bitmap? = null) {
    val image = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    canvas.drawColor(Color.rgb(16, 20, 40))
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    fun write(text: String, y: Float, size: Float, color: Int, bold: Boolean = false) {
        paint.textSize = size
        paint.color = color
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        canvas.drawText(TextUtils.ellipsize(text, paint, SIDE - 160f, TextUtils.TruncateAt.END).toString(), 80f, y, paint)
    }
    icon?.let { canvas.drawBitmap(it, null, Rect(SIDE - 280, 60, SIDE - 80, 260), Paint(Paint.FILTER_BITMAP_FLAG)) }
    write("🏆 Conquistas", 140f, 48f, Color.rgb(255, 200, 60), bold = true)
    write(title, 270f, 72f, Color.WHITE, bold = true)
    lines.forEachIndexed { index, line -> write(line, 420f + index * 100f, 48f, Color.WHITE) }

    val file = File(context.cacheDir, "cartoes").apply { mkdirs() }.resolve("cartao.png")
    file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.cartoes", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, "Compartilhar"))
}

/** Cartão de uma conquista: arte, nome, raridade e data. Sem a arte, o cartão sai só com o texto. */
suspend fun shareAchievement(context: Context, game: String, achievement: Achievement, store: Store) {
    val icon = achievement.image.takeIf { it.isNotEmpty() }?.let { url ->
        // Bitmap de hardware não pode ser desenhado em outro bitmap.
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
        (ImageLoader(context).execute(request).drawable as? BitmapDrawable)?.bitmap
    }
    val lines = listOfNotNull(
        game,
        if (achievement.ultraRare) "💎 Ultra rara" else null,
        achievement.reward(store).ifEmpty { null },
        achievement.details,
    )
    shareCard(context, achievement.name, lines, icon)
}
