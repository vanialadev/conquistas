package app.vaniala.achievements.android

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import java.io.File

private const val SIDE = 1080

/** Desenha a retrospectiva numa imagem quadrada e abre o compartilhar do sistema. */
fun shareCard(context: Context, title: String, lines: List<String>) {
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
    write("🏆 Conquistas", 140f, 48f, Color.rgb(255, 200, 60), bold = true)
    write(title, 270f, 72f, Color.WHITE, bold = true)
    lines.forEachIndexed { index, line -> write(line, 420f + index * 100f, 48f, Color.WHITE) }

    val file = File(context.cacheDir, "cartoes").apply { mkdirs() }.resolve("retrospectiva.png")
    file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.cartoes", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, "Compartilhar retrospectiva"))
}
