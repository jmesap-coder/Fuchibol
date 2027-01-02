package com.fuchibol.app.polla

import android.content.Context
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

private const val LADO = 384

/** La imagen elegida, derecha, recortada al centro y en unos 30 KB. Al rehacerla se pierde lo que trae escondido, como el lugar donde se tomó. */
fun achicar(c: Context, u: Uri): ByteArray? = runCatching {
    val r = c.contentResolver; val m = BitmapFactory.Options().apply { inJustDecodeBounds = true }; r.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, m) }
    val corto = minOf(m.outWidth, m.outHeight); if (corto <= 0) return null
    var paso = 1; while (corto / (paso * 2) >= LADO) paso *= 2
    val b = r.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = paso }) }!!
    val giro = runCatching { r.openInputStream(u)!!.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrDefault(1)
    val lado = minOf(b.width, b.height); val k = minOf(1f, LADO / lado.toFloat()); val t = Matrix().apply {
        postScale(k, k); when (giro) { 2 -> postScale(-1f, 1f); 3 -> postRotate(180f); 4 -> postScale(1f, -1f); 5 -> { postRotate(90f); postScale(-1f, 1f) }; 6 -> postRotate(90f); 7 -> { postRotate(-90f); postScale(-1f, 1f) }; 8 -> postRotate(-90f) }
    }
    val x = Bitmap.createBitmap(b, (b.width - lado) / 2, (b.height - lado) / 2, lado, lado, t, true)
    // lo transparente quedaría negro en JPEG
    val y = Bitmap.createBitmap(x.width, x.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(x, 0f, 0f, null) } }
    for (q in listOf(82, 65, 45)) { val o = ByteArrayOutputStream(); y.compress(Bitmap.CompressFormat.JPEG, q, o); if (o.size() <= 100_000) return o.toByteArray() }
    null
}.getOrNull()

/** Abre una foto de grupo. La pudo subir una app modificada: si es desmesurada, no se abre. */
fun abrirFoto(b: ByteArray): ImageBitmap? = runCatching {
    val m = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, m); if (m.outWidth !in 1..1024 || m.outHeight !in 1..1024) return null
    BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
}.getOrNull()
