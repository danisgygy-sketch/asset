package app.muse.core

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.math.roundToInt

/** One layer for [psd]: [pixels] (straight-alpha ARGB, canvas-sized) is read once, when its turn comes, so only one layer is in memory at a time. */
class PsdLayer(val name: String, val opacity: Float, val blend: String, val visible: Boolean, val pixels: () -> IntArray)

/** Photoshop's keys for [BLENDS]; add is its Linear Dodge. */
private val PSD_BLEND = mapOf(
    "normal" to "norm", "multiply" to "mul ", "screen" to "scrn", "overlay" to "over", "darken" to "dark", "lighten" to "lite",
    "color_dodge" to "div ", "color_burn" to "idiv", "add" to "lddg", "soft_light" to "sLit", "hard_light" to "hLit",
    "difference" to "diff", "exclusion" to "smud", "hue" to "hue ", "saturation" to "sat ", "color" to "colr", "luminosity" to "lum ",
)

/**
 * A layered Photoshop document (8-bit RGB), readable by Photoshop, Krita, GIMP, Procreate, Clip Studio and ibis Paint:
 * [layers] bottom first, each with its name, opacity, blend mode and visibility, plus the flattened [composite] for apps
 * that only show the picture. Channels are PackBits-compressed. [dpi] is stored as the print resolution.
 * shortcut: layers are written canvas-sized and folders, masks and live effects come out flattened into their layer; write bounds and groups if people round-trip big files.
 */
fun psd(w: Int, h: Int, layers: List<PsdLayer>, composite: IntArray, dpi: Int = 72): ByteArray {
    require(w in 1..30000 && h in 1..30000 && composite.size == w * h)
    val out = ByteArrayOutputStream()
    val d = DataOutputStream(out)
    d.writeBytes("8BPS"); d.writeShort(1); d.write(ByteArray(6)); d.writeShort(4); d.writeInt(h); d.writeInt(w); d.writeShort(8); d.writeShort(3)
    d.writeInt(0) // no colour mode data
    // image resources: ResolutionInfo (0x03ED), dpi as 16.16 fixed, unit pixels per inch
    val res = ByteArrayOutputStream().also { r ->
        DataOutputStream(r).apply { writeBytes("8BIM"); writeShort(0x03ED); writeShort(0); writeInt(16); repeat(2) { writeInt(dpi shl 16); writeShort(1); writeShort(1) } }
    }.toByteArray()
    d.writeInt(res.size); d.write(res)
    // layer records, then every layer's channel data
    val records = ByteArrayOutputStream(); val rd = DataOutputStream(records)
    val data = ByteArrayOutputStream()
    rd.writeShort(-layers.size) // negative: the composite's 4th channel is its transparency
    for (l in layers) {
        val px = l.pixels(); require(px.size == w * h)
        val channels = listOf(-1 to 24, 0 to 16, 1 to 8, 2 to 0).map { (id, shift) -> id to rleChannel(px, w, h, shift) }
        rd.writeInt(0); rd.writeInt(0); rd.writeInt(h); rd.writeInt(w); rd.writeShort(channels.size)
        channels.forEach { (id, bytes) -> rd.writeShort(id); rd.writeInt(2 + bytes.size); data.write(byteArrayOf(0, 1)); data.write(bytes) }
        rd.writeBytes("8BIM"); rd.writeBytes(PSD_BLEND[l.blend] ?: "norm")
        rd.writeByte((l.opacity.coerceIn(0f, 1f) * 255).roundToInt()); rd.writeByte(0); rd.writeByte(if (l.visible) 0 else 2); rd.writeByte(0)
        val ascii = l.name.map { if (it.code in 32..126) it else '_' }.joinToString("").take(255).toByteArray(Charsets.US_ASCII)
        val name = ByteArray((ascii.size + 1 + 3) / 4 * 4).also { it[0] = ascii.size.toByte(); ascii.copyInto(it, 1) }
        // the real name, any script, in a 'luni' block
        val uni = ByteArrayOutputStream().also { u -> DataOutputStream(u).apply { writeInt(l.name.length); writeChars(l.name); if ((4 + l.name.length * 2) % 4 != 0) writeShort(0) } }.toByteArray()
        rd.writeInt(4 + 4 + name.size + 12 + uni.size)
        rd.writeInt(0); rd.writeInt(0); rd.write(name)
        rd.writeBytes("8BIM"); rd.writeBytes("luni"); rd.writeInt(uni.size); rd.write(uni)
    }
    val info = records.toByteArray() + data.toByteArray()
    val padded = if (info.size % 2 == 1) info + 0 else info
    d.writeInt(4 + padded.size + 4); d.writeInt(padded.size); d.write(padded); d.writeInt(0)
    // the flattened picture: all row counts first, then the rows, channel by channel
    val comp = listOf(16, 8, 0, 24).map { rleChannel(composite, w, h, it) }
    d.writeShort(1)
    comp.forEach { c -> d.write(c, 0, h * 2) }
    comp.forEach { c -> d.write(c, h * 2, c.size - h * 2) }
    return out.toByteArray()
}

/** One 8-bit channel (the byte at [shift]) as PSD RLE: h big-endian row lengths, then the PackBits rows. */
private fun rleChannel(px: IntArray, w: Int, h: Int, shift: Int): ByteArray {
    val counts = ByteArray(h * 2); val rows = ByteArrayOutputStream()
    val row = ByteArray(w)
    for (y in 0 until h) {
        for (x in 0 until w) row[x] = (px[y * w + x] ushr shift).toByte()
        val before = rows.size()
        packBits(row, rows)
        val n = rows.size() - before
        counts[y * 2] = (n ushr 8).toByte(); counts[y * 2 + 1] = n.toByte()
    }
    return counts + rows.toByteArray()
}

internal fun packBits(src: ByteArray, out: ByteArrayOutputStream) {
    var i = 0
    while (i < src.size) {
        var run = 1
        while (i + run < src.size && run < 128 && src[i + run] == src[i]) run++
        if (run >= 2) { out.write(1 - run); out.write(src[i].toInt()); i += run; continue }
        // literals until the next pair of equal bytes
        var lit = 1
        while (i + lit < src.size && lit < 128 && !(i + lit + 1 < src.size && src[i + lit] == src[i + lit + 1])) lit++
        out.write(lit - 1); out.write(src, i, lit); i += lit
    }
}

internal fun unpackBits(src: ByteArray, size: Int): ByteArray {
    val out = ByteArrayOutputStream(); var i = 0
    while (out.size() < size) {
        val n = src[i++].toInt()
        if (n >= 0) { out.write(src, i, n + 1); i += n + 1 } else if (n != -128) { repeat(1 - n) { out.write(src[i].toInt()) }; i++ }
    }
    return out.toByteArray()
}

/** [bytes] (PNG or JPEG) marked as [dpi] for print: a PNG pHYs chunk after the header, or the JPEG's JFIF density. */
fun withDpi(bytes: ByteArray, dpi: Int): ByteArray {
    if (bytes.size > 33 && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte()) {
        // drop any pHYs already there, then put ours straight after IHDR (8-byte signature + 25-byte IHDR chunk)
        val out = ByteArrayOutputStream(); out.write(bytes, 0, 33)
        val ppm = (dpi / 0.0254).roundToInt()
        val body = ByteArrayOutputStream().also { DataOutputStream(it).apply { writeBytes("pHYs"); writeInt(ppm); writeInt(ppm); writeByte(1) } }.toByteArray()
        val crc = java.util.zip.CRC32().apply { update(body) }.value.toInt()
        DataOutputStream(out).apply { writeInt(9); write(body); writeInt(crc) }
        var i = 33
        while (i + 8 <= bytes.size) {
            val len = ((bytes[i].toInt() and 0xFF) shl 24) or ((bytes[i + 1].toInt() and 0xFF) shl 16) or ((bytes[i + 2].toInt() and 0xFF) shl 8) or (bytes[i + 3].toInt() and 0xFF)
            val type = String(bytes, i + 4, 4, Charsets.US_ASCII)
            val end = (i + 12 + len).coerceAtMost(bytes.size)
            if (type != "pHYs") out.write(bytes, i, end - i)
            i = end
        }
        return out.toByteArray()
    }
    if (bytes.size > 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
        val hasJfif = bytes.size > 18 && bytes[2] == 0xFF.toByte() && bytes[3] == 0xE0.toByte() && String(bytes, 6, 4, Charsets.US_ASCII) == "JFIF"
        val jfif = if (hasJfif) bytes.copyOf() else bytes.copyOfRange(0, 2) + byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0, 16) + "JFIF".toByteArray() + byteArrayOf(0, 1, 1, 0, 0, 0, 0, 0, 0, 0) + bytes.copyOfRange(2, bytes.size)
        jfif[13] = 1 // dots per inch
        jfif[14] = (dpi ushr 8).toByte(); jfif[15] = dpi.toByte(); jfif[16] = (dpi ushr 8).toByte(); jfif[17] = dpi.toByte()
        return jfif
    }
    return bytes
}

/** 300 for a canvas the size of one of the print presets, which are laid out at 300 dpi; else null. */
fun printDpi(w: Int, h: Int) = if (CANVAS_PRESETS.any { it.group == "Print" && ((it.width == w && it.height == h) || (it.width == h && it.height == w)) }) 300 else null
