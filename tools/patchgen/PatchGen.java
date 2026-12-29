import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.zip.GZIPOutputStream;

/**
 * Binary patch generator for Pocketfin app updates (JDK only, no dependencies). Usage:
 *   java -Xmx3g tools/patchgen/PatchGen.java OLD.apk NEW.apk OUT.patch
 * Algorithm: bsdiff (Colin Percival, BSD licence) with gzip instead of bzip2, so the app can apply it with java.util.zip.
 * Fast path (default): long exact runs shared by the old and new APK (all the unchanged native libraries and resources, ~99% of the file) are found
 * with a rolling hash and written as plain "copy from old" runs; only the stretches between them go through bsdiff. The output is the same
 * PFPATCH1 format, so installed apps apply it with the code they already have. "classic" as a 4th argument runs bsdiff over the whole file (slow).
 * "apply OLD PATCH OUT" rebuilds the new file from a patch, for checking.
 * File layout (little endian): "PFPATCH1" | newSize i64 | sha256(old) 32 | sha256(new) 32 | ctrlLen i64 | diffLen i64 | extraLen i64 | gz(ctrl) | gz(diff) | gz(extra)
 * ctrl is triples of i64: add length, copy length, seek in old.
 */
public class PatchGen {
    static byte[] old, nw; static int[] I, V;
    static int pos;

    static void split(int start, int len, int h) {
        if (len < 16) {
            for (int k = start; k < start + len; ) {
                int j = 1, x = V[I[k] + h];
                for (int i = 1; k + i < start + len; i++) {
                    if (V[I[k + i] + h] < x) { x = V[I[k + i] + h]; j = 0; }
                    if (V[I[k + i] + h] == x) { int t = I[k + j]; I[k + j] = I[k + i]; I[k + i] = t; j++; }
                }
                for (int i = 0; i < j; i++) V[I[k + i]] = k + j - 1;
                if (j == 1) I[k] = -1;
                k += j;
            }
            return;
        }
        int x = V[I[start + len / 2] + h], jj = 0, kk = 0;
        for (int i = start; i < start + len; i++) { if (V[I[i] + h] < x) jj++; if (V[I[i] + h] == x) kk++; }
        jj += start; kk += jj;
        int i = start, j = 0, k = 0;
        while (i < jj) {
            if (V[I[i] + h] < x) i++;
            else if (V[I[i] + h] == x) { int t = I[i]; I[i] = I[jj + j]; I[jj + j] = t; j++; }
            else { int t = I[i]; I[i] = I[kk + k]; I[kk + k] = t; k++; }
        }
        while (jj + j < kk) {
            if (V[I[jj + j] + h] == x) j++;
            else { int t = I[jj + j]; I[jj + j] = I[kk + k]; I[kk + k] = t; k++; }
        }
        if (jj > start) split(start, jj - start, h);
        for (i = 0; i < kk - jj; i++) V[I[jj + i]] = kk - 1;
        if (jj == kk - 1) I[jj] = -1;
        if (start + len > kk) split(kk, start + len - kk, h);
    }

    static void qsufsort() {
        int n = old.length; int[] buckets = new int[256];
        for (int i = 0; i < n; i++) buckets[old[i] & 255]++;
        for (int i = 1; i < 256; i++) buckets[i] += buckets[i - 1];
        for (int i = 255; i > 0; i--) buckets[i] = buckets[i - 1];
        buckets[0] = 0;
        for (int i = 0; i < n; i++) I[++buckets[old[i] & 255]] = i;
        I[0] = n;
        for (int i = 0; i < n; i++) V[i] = buckets[old[i] & 255];
        V[n] = 0;
        for (int i = 1; i < 256; i++) if (buckets[i] == buckets[i - 1] + 1) I[buckets[i]] = -1;
        I[0] = -1;
        for (int h = 1; I[0] != -(n + 1); h += h) {
            int len = 0, i = 0;
            while (i < n + 1) {
                if (I[i] < 0) { len -= I[i]; i -= I[i]; }
                else { if (len != 0) I[i - len] = -len; len = V[I[i]] + 1 - i; split(i, len, h); i += len; len = 0; }
            }
            if (len != 0) I[i - len] = -len;
        }
        for (int i = 0; i < n + 1; i++) I[V[i]] = i;
    }

    static int matchlen(int o, int nOff) {
        int i = 0; int max = Math.min(old.length - o, nw.length - nOff);
        while (i < max && old[o + i] == nw[nOff + i]) i++;
        return i;
    }
    static int cmp(int o, int nOff) {
        int max = Math.min(old.length - o, nw.length - nOff);
        for (int i = 0; i < max; i++) { int a = old[o + i] & 255, b = nw[nOff + i] & 255; if (a != b) return a < b ? -1 : 1; }
        return 0;
    }
    static int search(int nOff, int st, int en) {
        while (en - st >= 2) { int x = st + (en - st) / 2; if (cmp(I[x], nOff) < 0) st = x; else en = x; }
        int x = matchlen(I[st], nOff), y = matchlen(I[en], nOff);
        if (x > y) { pos = I[st]; return x; } else { pos = I[en]; return y; }
    }

    static byte[] sha(byte[] b) throws Exception { return MessageDigest.getInstance("SHA-256").digest(b); }
    static byte[] gz(byte[] b, int len) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(o) { { def.setLevel(9); } }) { g.write(b, 0, len); }
        return o.toByteArray();
    }
    static void i64(ByteArrayOutputStream o, long v) { byte[] b = new byte[8]; ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).putLong(v); o.write(b, 0, 8); }

    // ---- output state shared by the exact runs and the bsdiff of the gaps ----
    static final java.util.ArrayList<long[]> triples = new java.util.ArrayList<>();   // {add, copy, startInOld}
    static ByteArrayOutputStream rawDiff = new ByteArrayOutputStream(), rawExtra = new ByteArrayOutputStream();
    static GZIPOutputStream gzDiff, gzExtra;
    static GZIPOutputStream newGz(ByteArrayOutputStream o) throws IOException { return new GZIPOutputStream(o, 1 << 16) { { def.setLevel(6); } }; }
    static final byte[] ZERO = new byte[1 << 16];
    static void zeros(long n) throws IOException { while (n > 0) { int k = (int) Math.min(n, ZERO.length); gzDiff.write(ZERO, 0, k); n -= k; } }

    static byte[] cDb, cEb; static int cDblen, cEblen; static final java.util.ArrayList<long[]> cOps = new java.util.ArrayList<>();
    /** bsdiff of oldB against newB. Leaves the diff bytes, extra bytes and the {add, copy, startInOldB} steps in cDb/cEb/cOps. */
    static void core(byte[] oldB, byte[] newB) throws Exception {
        old = oldB; nw = newB; cOps.clear();
        int n = old.length, m = nw.length;
        I = new int[n + 1]; V = new int[n + 1];
        qsufsort(); V = null;
        byte[] db = new byte[m + 1], eb = new byte[m + 1]; int dblen = 0, eblen = 0;
        int scan = 0, len = 0, lastscan = 0, lastpos = 0, lastoffset = 0;
        while (scan < m) {
            int oldscore = 0; int scsc;
            scan += len; scsc = scan;
            for (; scan < m; scan++) {
                len = search(scan, 0, n);
                for (; scsc < scan + len; scsc++) if (scsc + lastoffset < n && old[scsc + lastoffset] == nw[scsc]) oldscore++;
                if ((len == oldscore && len != 0) || len > oldscore + 8) break;
                if (scan + lastoffset < n && old[scan + lastoffset] == nw[scan]) oldscore--;
            }
            if (len != oldscore || scan == m) {
                int s = 0, Sf = 0, lenf = 0;
                for (int i = 0; lastscan + i < scan && lastpos + i < n; ) {
                    if (old[lastpos + i] == nw[lastscan + i]) s++;
                    i++;
                    if (s * 2 - i > Sf * 2 - lenf) { Sf = s; lenf = i; }
                }
                int lenb = 0;
                if (scan < m) {
                    s = 0; int Sb = 0;
                    for (int i = 1; scan >= lastscan + i && pos >= i; i++) {
                        if (old[pos - i] == nw[scan - i]) s++;
                        if (s * 2 - i > Sb * 2 - lenb) { Sb = s; lenb = i; }
                    }
                }
                if (lastscan + lenf > scan - lenb) {
                    int overlap = (lastscan + lenf) - (scan - lenb); s = 0; int Ss = 0, lens = 0;
                    for (int i = 0; i < overlap; i++) {
                        if (nw[lastscan + lenf - overlap + i] == old[lastpos + lenf - overlap + i]) s++;
                        if (nw[scan - lenb + i] == old[pos - lenb + i]) s--;
                        if (s > Ss) { Ss = s; lens = i + 1; }
                    }
                    lenf += lens - overlap; lenb -= lens;
                }
                for (int i = 0; i < lenf; i++) db[dblen + i] = (byte) (nw[lastscan + i] - old[lastpos + i]);
                int extra = (scan - lenb) - (lastscan + lenf);
                for (int i = 0; i < extra; i++) eb[eblen + i] = nw[lastscan + lenf + i];
                dblen += lenf; eblen += extra;
                cOps.add(new long[]{lenf, extra, lastpos});
                lastscan = scan - lenb; lastpos = pos - lenb; lastoffset = pos - scan;
            }
        }
        cDb = db; cEb = eb; cDblen = dblen; cEblen = eblen;
        I = null; old = null; nw = null;
    }

    /** bsdiff of the whole of oldB against newB, appended to the output as it is (classic mode). */
    static void diffRange(byte[] oldB, byte[] newB) throws Exception {
        core(oldB, newB);
        for (long[] t : cOps) triples.add(new long[]{t[0], t[1], t[2]});
        gzDiff.write(cDb, 0, cDblen); gzExtra.write(cEb, 0, cEblen);
    }

    // Walking the steps of the residual bsdiff in new-file order, so that exact runs can be put between them.
    static int opJ = 0; static boolean opInAdd = true; static long opRem; static int dbPos = 0, ebPos = 0; static long lastEnd = 0, resPos = 0;
    static long[] resStart, absStart, segLen;
    static void takeNew(long want) throws IOException {
        while (want > 0) {
            if (opJ >= cOps.size()) throw new IllegalStateException("residual steps ran out");
            long[] t = cOps.get(opJ);
            if (opInAdd && opRem < 0) { opRem = t[0]; resPos = t[2]; }
            if (!opInAdd && opRem < 0) opRem = t[1];
            if (opRem == 0) { if (opInAdd) { opInAdd = false; opRem = -1; } else { opInAdd = true; opRem = -1; opJ++; } continue; }
            long k = Math.min(want, opRem);
            if (opInAdd) {
                long left = k;
                while (left > 0) {
                    int si = java.util.Arrays.binarySearch(resStart, resPos); if (si < 0) si = -si - 2;
                    long inSeg = resPos - resStart[si], piece = Math.min(left, segLen[si] - inSeg);
                    triples.add(new long[]{piece, 0, absStart[si] + inSeg}); lastEnd = absStart[si] + inSeg + piece;
                    gzDiff.write(cDb, dbPos, (int) piece); dbPos += piece; resPos += piece; left -= piece;
                }
            } else {
                triples.add(new long[]{0, k, lastEnd}); gzExtra.write(cEb, ebPos, (int) k); ebPos += k;
            }
            opRem -= k; want -= k;
        }
    }

    static final int W = 32, MIN_RUN = 128, COPY_MIN = Integer.getInteger("copymin", 4096), PAD = Integer.getInteger("pad", 0);
    /** True if the 32 bytes at p are all the same byte (zero padding and the like match everywhere, so they are not used as anchors). */
    static boolean flat(byte[] b, int p) { byte x = b[p]; for (int i = 1; i < W; i++) if (b[p + i] != x) return false; return true; }
    /** Exact runs {oldStart, newStart, length}, increasing in both files, found with a rolling hash of 32-byte blocks of the old file. */
    static java.util.ArrayList<int[]> findRuns(byte[] o, byte[] w) {
        final long P = 0x9E3779B97F4A7C15L; long pw = 1; for (int i = 0; i < W; i++) pw *= P;
        int bits = 24; while ((1 << bits) < (o.length / W) * 3 && bits < 28) bits++;
        int mask = (1 << bits) - 1; int[] tab = new int[1 << bits]; java.util.Arrays.fill(tab, -1); short[] tag = new short[1 << bits];
        long h = 0;
        for (int p = 0; p + W <= o.length; p += W) {
            if (flat(o, p)) continue;
            h = 0; for (int i = 0; i < W; i++) h = h * P + (o[p + i] & 255) + 1;
            int slot = (int) (h >>> 40) & mask; short t = (short) (h >>> 20);
            for (int k = 0; k < 4; k++) { int s2 = (slot + k) & mask; if (tab[s2] < 0) { tab[s2] = p; tag[s2] = t; break; } }
        }
        java.util.ArrayList<int[]> runs = new java.util.ArrayList<>();
        int i = 0, prevNewEnd = 0, prevOldEnd = 0, m = w.length; long lastDelta = 0;
        while (i + W <= m) {
            h = 0; for (int k = 0; k < W; k++) h = h * P + (w[i + k] & 255) + 1;
            boolean jumped = false;
            while (true) {
                int slot = (int) (h >>> 40) & mask; short t = (short) (h >>> 20); int hit = -1; long bestD = Long.MAX_VALUE;
                if (!flat(w, i))
                for (int k = 0; k < 4; k++) {
                    int s2 = (slot + k) & mask; int c = tab[s2]; if (c < 0) break;
                    if (tag[s2] != t || c < prevOldEnd || c - prevOldEnd > (long) (i - prevNewEnd) + (8 << 20)) continue;   // stay in order, and do not leap far ahead of where the new file is
                    boolean eq = true; for (int q = 0; q < W; q++) if (o[c + q] != w[i + q]) { eq = false; break; }
                    if (eq) { long d = Math.abs((long) (c - i) - lastDelta); if (d < bestD) { bestD = d; hit = c; } }
                }
                if (hit >= 0) {
                    int fo = hit + W, fn = i + W;
                    while (fo < o.length && fn < m && o[fo] == w[fn]) { fo++; fn++; }
                    int bo = hit, bn = i;
                    while (bo > prevOldEnd && bn > prevNewEnd && o[bo - 1] == w[bn - 1]) { bo--; bn--; }
                    if (fn - bn >= MIN_RUN) { runs.add(new int[]{bo, bn, fn - bn}); prevOldEnd = fo; prevNewEnd = fn; lastDelta = (long) fo - fn; i = fn; jumped = true; break; }
                }
                if (i + W >= m) { i = m; break; }
                h = h * P + (w[i + W] & 255) + 1 - ((w[i] & 255) + 1) * pw; i++;
            }
            if (!jumped && i >= m) break;
        }
        return runs;
    }

    public static void main(String[] a) throws Exception {
        Thread t = new Thread(null, () -> { try { if (a[0].equals("apply")) apply(a); else run(a); } catch (Exception e) { e.printStackTrace(); System.exit(1); } }, "pg", 1L << 29);
        t.start(); t.join();
    }

    static void run(String[] a) throws Exception {
        byte[] o = Files.readAllBytes(Path.of(a[0])), w = Files.readAllBytes(Path.of(a[1]));
        boolean classic = a.length > 3 && a[3].equals("classic");
        long t0 = System.currentTimeMillis();
        gzDiff = newGz(rawDiff); gzExtra = newGz(rawExtra);
        if (classic) diffRange(o, w);
        else {
            java.util.ArrayList<int[]> runs = findRuns(o, w), kept = new java.util.ArrayList<>();
            System.err.println("runs " + runs.size() + " found in " + (System.currentTimeMillis() - t0) / 1000.0 + " s");
            int po = 0; long exact = 0;
            for (int[] r : runs) {
                int ro = r[0], rn = r[1], rl = r[2];
                if (ro < po) { int tr = po - ro; ro += tr; rn += tr; rl -= tr; }   // keep old positions increasing
                if (rl < COPY_MIN) continue;                                         // short runs stay inside the stretch handed to bsdiff
                kept.add(new int[]{ro, rn, rl}); po = ro + rl; exact += rl;
            }
            // Everything the exact runs do not cover, old and new: the old pieces are joined into one buffer, the new pieces into another, and bsdiff runs once over those.
            int cnt = kept.size() + 1; resStart = new long[cnt]; absStart = new long[cnt]; segLen = new long[cnt];
            ByteArrayOutputStream ro2 = new ByteArrayOutputStream(), rn2 = new ByteArrayOutputStream(); long[] newGap = new long[cnt]; int po2 = 0, pn2 = 0, q = 0;
            for (int k = 0; k <= kept.size(); k++) {
                int ro = k < kept.size() ? kept.get(k)[0] : o.length, rn = k < kept.size() ? kept.get(k)[1] : w.length;
                resStart[k] = ro2.size(); absStart[k] = po2; segLen[k] = ro - po2; ro2.write(o, po2, ro - po2);
                newGap[k] = rn - pn2; rn2.write(w, pn2, rn - pn2);
                if (k < kept.size()) { po2 = ro + kept.get(k)[2]; pn2 = rn + kept.get(k)[2]; }
            }
            // drop empty old segments so the lookup by position stays unambiguous
            java.util.ArrayList<long[]> sg = new java.util.ArrayList<>();
            for (int k = 0; k < cnt; k++) if (segLen[k] > 0) sg.add(new long[]{resStart[k], absStart[k], segLen[k]});
            resStart = new long[sg.size()]; absStart = new long[sg.size()]; segLen = new long[sg.size()];
            for (int k = 0; k < sg.size(); k++) { resStart[k] = sg.get(k)[0]; absStart[k] = sg.get(k)[1]; segLen[k] = sg.get(k)[2]; }
            byte[] resOld = ro2.toByteArray(), resNew = rn2.toByteArray();
            System.err.printf("exact runs cover %.2f%% of new; bsdiff over %d old and %d new bytes left%n", 100.0 * exact / w.length, resOld.length, resNew.length);
            if (resNew.length > 0) { if (resOld.length < 16) { cOps.clear(); cOps.add(new long[]{0, resNew.length, 0}); cEb = resNew; cDb = new byte[0]; } else core(resOld, resNew); }
            opJ = 0; opInAdd = true; opRem = -1;
            for (int k = 0; k <= kept.size(); k++) {
                takeNew(newGap[k]);
                if (k < kept.size()) { int[] r = kept.get(k); triples.add(new long[]{r[2], 0, r[0]}); zeros(r[2]); lastEnd = (long) r[0] + r[2]; }
            }
            System.err.printf("%d steps, %.1f s%n", triples.size(), (System.currentTimeMillis() - t0) / 1000.0);
        }
        gzDiff.close(); gzExtra.close();
        ByteArrayOutputStream ctrl = new ByteArrayOutputStream();
        for (int k = 0; k < triples.size(); k++) {
            long[] c = triples.get(k); long next = k + 1 < triples.size() ? triples.get(k + 1)[2] : c[2] + c[0];
            i64(ctrl, c[0]); i64(ctrl, c[1]); i64(ctrl, next - (c[2] + c[0]));
        }
        byte[] c = ctrl.toByteArray();
        byte[] gc = gz(c, c.length), gd = rawDiff.toByteArray(), ge = rawExtra.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("PFPATCH1".getBytes()); i64(out, w.length); out.write(sha(o)); out.write(sha(w)); i64(out, gc.length); i64(out, gd.length); i64(out, ge.length);
        out.write(gc); out.write(gd); out.write(ge);
        Files.write(Path.of(a[2]), out.toByteArray());
        System.err.printf("old %d new %d patch %d bytes (%.2f%% of new), %d s%n", o.length, w.length, out.size(), 100.0 * out.size() / w.length, (System.currentTimeMillis() - t0) / 1000);
    }

    /** Rebuilds the new file from OLD and PATCH (same steps as the app) and prints its SHA-256; used to check a patch. Usage: apply OLD PATCH OUT */
    static void apply(String[] a) throws Exception {
        byte[] o = Files.readAllBytes(Path.of(a[1])), p = Files.readAllBytes(Path.of(a[2]));
        ByteBuffer b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN);
        long newSize = b.getLong(8), cl = b.getLong(80), dl = b.getLong(88), el = b.getLong(96); int H = 104;
        java.util.function.Function<int[], DataInputStream> sec = r -> { try { return new DataInputStream(new java.util.zip.GZIPInputStream(new ByteArrayInputStream(p, r[0], r[1]), 1 << 16)); } catch (IOException e) { throw new RuntimeException(e); } };
        DataInputStream ctrl = sec.apply(new int[]{H, (int) cl}), diff = sec.apply(new int[]{H + (int) cl, (int) dl}), extra = sec.apply(new int[]{H + (int) cl + (int) dl, (int) el});
        byte[] out = new byte[(int) newSize]; int np = 0; long op = 0; byte[] t8 = new byte[8];
        java.util.function.Supplier<Long> rd = () -> { try { ctrl.readFully(t8); return ByteBuffer.wrap(t8).order(ByteOrder.LITTLE_ENDIAN).getLong(); } catch (IOException e) { throw new RuntimeException(e); } };
        while (np < newSize) {
            long add = rd.get(), copy = rd.get(), seek = rd.get();
            diff.readFully(out, np, (int) add);
            for (int i = 0; i < add; i++) if (op + i >= 0 && op + i < o.length) out[np + i] += o[(int) (op + i)];
            np += add; op += add; extra.readFully(out, np, (int) copy); np += copy; op += seek;
        }
        Files.write(Path.of(a[3]), out);
        String got = java.util.HexFormat.of().formatHex(sha(out)), want = java.util.HexFormat.of().formatHex(p, 48, 80);
        System.err.println(got.equals(want) ? "OK rebuilt file matches the patch's checksum" : "MISMATCH");
        if (!got.equals(want)) System.exit(2);
    }
}
