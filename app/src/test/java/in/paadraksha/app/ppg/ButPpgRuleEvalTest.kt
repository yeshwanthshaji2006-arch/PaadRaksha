package `in`.paadraksha.app.ppg

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Measures the app's rule-based quality check (PpgSignal.analyse) on real smartphone recordings:
 * BUT PPG v2.0.0 (PhysioNet, CC BY 4.0), 10 s each, expert label good/poor (positive = good).
 * Needs ml/data/butppg/butppg_rgb.csv (ml/export_butppg_rgb.py); skipped when absent.
 *
 * 1. Current PpgConfig on all records.
 * 2. Tuning: grid over beat-shape and motion cut-offs on finger recordings of EVEN subject numbers,
 *    keeping specificity (poor signals rejected) ≥ 0.90; the chosen setting is reported on ODD
 *    subjects only (held out by subject).
 * Writes build/ppg-rule-eval.txt. Records numbers; not a pass/fail test.
 */
class ButPpgRuleEvalTest {
    private class Rec(val id: Int, val label: Int, val site: String, val frames: List<PpgFrame>) { val subject get() = id / 1000 }

    private data class M(val n: Int, val tp: Int, val fn: Int, val tn: Int, val fp: Int) {
        val acc get() = (tp + tn).toDouble() / n
        val sens get() = tp.toDouble() / (tp + fn).coerceAtLeast(1)
        val spec get() = tn.toDouble() / (tn + fp).coerceAtLeast(1)
        override fun toString() = "n=%4d acc=%.3f sens_good=%.3f spec_poor=%.3f (tp=%d fn=%d tn=%d fp=%d)".format(n, acc, sens, spec, tp, fn, tn, fp)
    }

    private fun measure(recs: List<Rec>, cfg: PpgConfig): M {
        var tp = 0; var fn = 0; var tn = 0; var fp = 0
        for (r in recs) {
            val ok = PpgSignal.analyse(r.frames, cfg).readable
            when { r.label == 1 && ok -> tp++; r.label == 1 -> fn++; ok -> fp++; else -> tn++ }
        }
        return M(recs.size, tp, fn, tn, fp)
    }

    @Test fun evaluateRuleSqi() {
        val csv = listOf(File("../ml/data/butppg/butppg_rgb.csv"), File("ml/data/butppg/butppg_rgb.csv")).firstOrNull { it.exists() }
        assumeTrue("BUT PPG export not present", csv != null)
        val recs = csv!!.readLines().filter { it.isNotBlank() }.map { line ->
            val p = line.split(',')
            val red = p.subList(3, 303).map { it.toDouble() }; val green = p.subList(303, 603).map { it.toDouble() }
            Rec(p[0].toInt(), p[1].toInt(), p[2], red.indices.map { PpgFrame(it * 33_333_333L, red[it], green[it], 0.0) })
        }
        // 10 s recordings: allow 6 beats (the app records 20+ s).
        val base = PpgConfig(minBeats = 6)
        val sb = StringBuilder("BUT PPG rule-SQI evaluation, positive = good quality\n\n1) PpgConfig as shipped before tuning\n")
        for (site in listOf("all", "finger", "ear")) sb.append("  %-6s %s\n".format(site, measure(recs.filter { site == "all" || it.site == site }, base)))

        val finger = recs.filter { it.site == "finger" }
        val tune = finger.filter { it.subject % 2 == 0 }; val held = finger.filter { it.subject % 2 == 1 }
        var best: Pair<PpgConfig, M>? = null
        for (corr in listOf(0.5, 0.6, 0.7, 0.8)) for (sqi in listOf(0.4, 0.5, 0.6, 0.7, 0.75)) for (share in listOf(0.5, 0.6))
            for (motion in listOf(0.04, 0.08, 0.15)) {
                val c = base.copy(beatMinCorrelation = corr, minSqi = sqi, minGoodBeatShare = share, motionMaxRelativeDrift = motion)
                val m = measure(tune, c)
                if (m.spec >= 0.90 && (best == null || (m.sens + m.spec) > (best.second.sens + best.second.spec))) best = c to m
            }
        sb.append("\n2) Tuned on finger recordings, even subject numbers (spec >= 0.90 constraint)\n")
        val (c, m) = best!!
        sb.append("  chosen: beatMinCorrelation=${c.beatMinCorrelation} minSqi=${c.minSqi} minGoodBeatShare=${c.minGoodBeatShare} motionMaxRelativeDrift=${c.motionMaxRelativeDrift}\n")
        sb.append("  tune  (even subjects) $m\n")
        sb.append("  HELD-OUT (odd subjects, finger) ${measure(held, c)}\n")
        sb.append("  held-out ear (odd subjects)     ${measure(recs.filter { it.site == "ear" && it.subject % 2 == 1 }, c)}\n")
        sb.append("  shipped default now (all finger) ${measure(finger, PpgConfig(minBeats = 6))}\n")
        File("build").mkdirs(); File("build/ppg-rule-eval.txt").writeText(sb.toString())
        // Per-record rule decision with the shipped config, for the rule + CNN combination (ml/eval_ppg_combined.py).
        val shipped = PpgConfig(minBeats = 6)
        File("build/ppg-rule-per-record.csv").writeText(recs.joinToString("\n") { "${it.id},${if (PpgSignal.analyse(it.frames, shipped).readable) 1 else 0}" })
        println(sb)
    }
}
