package com.deanxworld.ui

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.ui.world.island.Bake
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.SpriteFor
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/** Writes preview PNGs of the island (terrain + sprites) to build/island-preview for a visual check. */
class IslandDumpTest {
    private fun render(name: String, inputs: TownInputs, seed: Long) {
        val map = IslandGenerator.generate(seed)
        val town = TownPlanner(map, inputs).plan()
        val baked = Bake.of(town)
        val out = baked.px.copyOf()
        for (s in town.structures) {
            val sp = SpriteFor.of(s, inputs.scale == ScaleStyle.MONUMENTAL, 0) ?: continue
            val x0 = s.x - sp.w / 2
            val y0 = s.y - sp.h
            for (y in 0 until sp.h) for (x in 0 until sp.w) {
                val c = sp.px[y * sp.w + x]
                if (c != 0 && x0 + x in 0 until baked.w && y0 + y in 0 until baked.h) out[(y0 + y) * baked.w + x0 + x] = c
            }
        }
        val dir = File("build/island-preview").apply { mkdirs() }
        writePng(File(dir, "$name.png"), out, baked.w, baked.h, 3)
        println("$name: ${town.structures.size} structures, ${town.roads.size} roads, ${town.houses.size} homes")
    }

    /** Every motif at tiers 1-3, on a grass background, for a visual check. */
    private fun motifSheet() {
        val sprites = com.deanxworld.domain.model.Motif.entries.flatMap { m -> (1..3).map { com.deanxworld.ui.world.island.Motifs.sprite(m, it) } }
        val cellW = sprites.maxOf { it.w } + 4
        val cellH = sprites.maxOf { it.h } + 4
        val w = cellW * 3
        val h = cellH * com.deanxworld.domain.model.Motif.entries.size
        val out = IntArray(w * h) { 0xFF5FA04A.toInt() }
        sprites.forEachIndexed { i, sp ->
            val ox = (i % 3) * cellW + (cellW - sp.w) / 2
            val oy = (i / 3) * cellH + (cellH - sp.h) - 2
            for (y in 0 until sp.h) for (x in 0 until sp.w) { val c = sp.px[y * sp.w + x]; if (c != 0) out[(oy + y) * w + ox + x] = c }
        }
        writePng(File(File("build/island-preview").apply { mkdirs() }, "motifs.png"), out, w, h, 6)
    }

    private fun writePng(f: File, px: IntArray, w: Int, h: Int, scale: Int) {
        val raw = ByteArrayOutputStream()
        for (y in 0 until h * scale) {
            raw.write(0)
            for (x in 0 until w * scale) {
                val c = px[(y / scale) * w + x / scale]
                raw.write((c shr 16) and 0xFF); raw.write((c shr 8) and 0xFF); raw.write(c and 0xFF)
            }
        }
        val z = ByteArrayOutputStream()
        DeflaterOutputStream(z).use { it.write(raw.toByteArray()) }
        val o = DataOutputStream(f.outputStream())
        o.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        fun chunk(type: String, data: ByteArray) {
            o.writeInt(data.size); val t = type.toByteArray(); o.write(t); o.write(data)
            val crc = CRC32(); crc.update(t); crc.update(data); o.writeInt(crc.value.toInt())
        }
        val ihdr = ByteArrayOutputStream().apply { DataOutputStream(this).run { writeInt(w * scale); writeInt(h * scale); writeByte(8); writeByte(2); writeByte(0); writeByte(0); writeByte(0) } }
        chunk("IHDR", ihdr.toByteArray()); chunk("IDAT", z.toByteArray()); chunk("IEND", ByteArray(0)); o.close()
    }

    private fun inputs(eraMax: Int, scale: ScaleStyle) = TownInputs(
        unlocked = TechCatalog.nodes.filter { it.era <= eraMax }.map { it.id }.toSet(),
        era = eraMax, population = 300, avgLevel = 20, years = 50, civicPlanners = 10, civicLevel = 200, architects = 10,
        scale = scale, buildingTechProjects = if (eraMax < 5) mapOf("STEAM_POWER" to 99L).filterKeys { eraMax < 2 } else emptyMap(),
        sites = listOf(TownInputs.Decreed(40, "Great Observatory Dome", null, null)),
        landmarks = listOf(TownInputs.Decreed(39, "Sanctuary", 1_570_000_000_000, "Theoretical, Minimalist")),
    )

    @Test fun dump() {
        render("dean-era2-minimal", inputs(2, ScaleStyle.MINIMALIST), 1797320969088L)
        render("dean-era5-monumental", inputs(5, ScaleStyle.MONUMENTAL), 1797320969088L)
        render("dean-era2-beauty3", inputs(2, ScaleStyle.MINIMALIST).copy(beautyTier = 3), 1797320969088L)
        val palace = mapOf(
            "SANCTUARY" to com.deanxworld.ui.world.island.RemodelLook(com.deanxworld.domain.model.Motif.PALACE, 1, null, null, "Prophet's Sanctuary"),
            "LANDMARK:39" to com.deanxworld.ui.world.island.RemodelLook(null, 0, 41L, com.deanxworld.domain.model.Motif.SPIRE, "Sanctuary"),
        )
        render("dean-era2-palace", inputs(2, ScaleStyle.MINIMALIST).copy(remodels = palace), 1797320969088L)
        motifSheet()
        render("seed7-era0", inputs(0, ScaleStyle.MINIMALIST).copy(population = 40, civicPlanners = 0, architects = 0), 7L)
    }
}
