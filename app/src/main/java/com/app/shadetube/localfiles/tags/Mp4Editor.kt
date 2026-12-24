package com.app.shadetube.localfiles.tags

import com.app.shadetube.downloads.Mp4Tags
import java.io.ByteArrayOutputStream

/** Edits the iTunes items of a `moov` box; every other item and box keeps its bytes. */
internal object Mp4Editor {
    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(payload.size + 8)
        val n = payload.size + 8
        for (s in intArrayOf(24, 16, 8, 0)) out.write(n ushr s)
        for (c in type) out.write(c.code) // '©' is 0xA9 in Latin-1 too
        out.write(payload)
        return out.toByteArray()
    }

    private fun data(type: Int, payload: ByteArray) = box("data", byteArrayOf(0, 0, 0, type.toByte(), 0, 0, 0, 0) + payload)

    private fun be32(b: ByteArray, at: Int): Long = (0 until 4).fold(0L) { v, i -> (v shl 8) or (b[at + i].toLong() and 0xFF) }

    fun editMoov(moov: ByteArray, edit: TagEdit): ByteArray {
        val header = if (be32(moov, 0) == 1L) 16 else 8
        val kids = Mp4Tags.children(moov, header, moov.size)
        val udta = kids.firstOrNull { it.type == "udta" }
        val out = ByteArrayOutputStream(moov.size + 1024)
        for (k in kids) {
            if (k === udta) out.write(box("udta", editUdta(moov, k, edit))) else out.write(moov, k.start, k.end - k.start)
        }
        if (udta == null) out.write(box("udta", newMeta(edit)))
        return box("moov", out.toByteArray())
    }

    private fun newMeta(edit: TagEdit): ByteArray {
        val empty = Mp4Tags.buildMeta(Mp4Tags.Tags(encoder = ""))
        return editMeta(empty, Mp4Tags.children(empty, 0, empty.size).single(), edit)
    }

    private fun editUdta(b: ByteArray, udta: Mp4Tags.Box, edit: TagEdit): ByteArray {
        val kids = Mp4Tags.children(b, udta.dataStart, udta.end)
        val meta = kids.firstOrNull { it.type == "meta" }
        val out = ByteArrayOutputStream()
        for (k in kids) if (k === meta) out.write(editMeta(b, k, edit)) else out.write(b, k.start, k.end - k.start)
        if (meta == null) out.write(newMeta(edit))
        // QuickTime ends the list with four zero bytes.
        val end = kids.lastOrNull()?.end ?: udta.dataStart
        out.write(b, end, udta.end - end)
        return out.toByteArray()
    }

    private fun editMeta(b: ByteArray, meta: Mp4Tags.Box, edit: TagEdit): ByteArray {
        // A full box (version + flags) in iTunes files; QuickTime files go straight to the hdlr.
        val plain = meta.end - meta.dataStart >= 8 && String(b, meta.dataStart + 4, 4, Charsets.ISO_8859_1) == "hdlr"
        val from = meta.dataStart + if (plain) 0 else 4
        if (from > meta.end) throw DamagedFileException("mp4: meta box")
        val kids = Mp4Tags.children(b, from, meta.end)
        val hdlr = kids.firstOrNull { it.type == "hdlr" }
        if (hdlr != null && hdlr.end - hdlr.dataStart >= 12 && String(b, hdlr.dataStart + 8, 4, Charsets.ISO_8859_1) == "mdta") {
            throw UnsupportedTagsException("mp4: QuickTime metadata keys")
        }
        val out = ByteArrayOutputStream()
        out.write(b, meta.dataStart, from - meta.dataStart)
        val ilst = kids.firstOrNull { it.type == "ilst" }
        for (k in kids) if (k === ilst) out.write(editIlst(b, k, edit)) else out.write(b, k.start, k.end - k.start)
        if (ilst == null) out.write(editIlst(b, null, edit))
        return box("meta", out.toByteArray())
    }

    private class Item(val type: String, val bytes: ByteArray)

    private fun editIlst(b: ByteArray, ilst: Mp4Tags.Box?, edit: TagEdit): ByteArray {
        val items = ArrayList<Item>()
        if (ilst != null) for (k in Mp4Tags.children(b, ilst.dataStart, ilst.end)) items += Item(k.type, b.copyOfRange(k.start, k.end))

        /** The first of [types] is written; the rest are other forms of the same thing. */
        fun set(types: List<String>, payload: ByteArray?) {
            val at = items.indexOfFirst { it.type in types }
            items.removeAll { it.type in types }
            if (payload != null) items.add(if (at < 0) items.size else at, Item(types[0], box(types[0], payload)))
        }
        fun text(types: List<String>, s: String) = set(types, if (s.isEmpty()) null else data(1, s.toByteArray(Charsets.UTF_8)))
        fun number(type: String, n: Int, size: Int) {
            // Two reserved bytes, the number, the total (kept), and for a track two more.
            val old = items.firstOrNull { it.type == type }?.let { firstData(it.bytes) }
            val p = if (old != null && old.size >= 6) old.copyOf() else ByteArray(size)
            p[2] = (n ushr 8).toByte(); p[3] = n.toByte()
            set(listOf(type), if (n > 0) data(0, p) else null)
        }

        edit.title?.let { text(listOf("©nam"), it) }
        edit.artists?.let { text(listOf("©ART"), it.joinToString("; ")) }
        edit.album?.let { text(listOf("©alb"), it) }
        edit.albumArtist?.let { text(listOf("aART"), it) }
        edit.genre?.let { text(listOf("©gen", "gnre"), it) }
        edit.year?.let { text(listOf("©day"), if (it > 0) it.toString() else "") }
        edit.trackNumber?.let { number("trkn", it, 8) }
        edit.discNumber?.let { number("disk", it, 6) }
        when (val cover = edit.cover) {
            CoverEdit.Keep -> {}
            CoverEdit.Remove -> set(listOf("covr"), null)
            is CoverEdit.Set -> {
                // Several pictures share one item; the first is the front.
                val new = ByteArrayOutputStream()
                new.write(data(Mp4Tags.imageType(cover.image), cover.image))
                items.firstOrNull { it.type == "covr" }?.bytes?.let { old ->
                    var first = true
                    for (k in Mp4Tags.children(old, 8, old.size)) {
                        if (k.type == "data" && first) first = false else new.write(old, k.start, k.end - k.start)
                    }
                }
                set(listOf("covr"), new.toByteArray())
            }
        }
        val out = ByteArrayOutputStream()
        for (i in items) out.write(i.bytes)
        return box("ilst", out.toByteArray())
    }

    private fun firstData(item: ByteArray): ByteArray? =
        Mp4Tags.children(item, 8, item.size).firstOrNull { it.type == "data" && it.end - it.dataStart >= 8 }
            ?.let { item.copyOfRange(it.dataStart + 8, it.end) }
}
