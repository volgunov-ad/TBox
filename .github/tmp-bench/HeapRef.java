import java.io.*;
import java.util.*;

/** TEMPORARY: samples Object[] in an hprof and walks referrers level by level. */
public class HeapRef {
    static final Map<Long, String> utf = new HashMap<>();
    static final Map<Long, String> classNames = new HashMap<>();
    static final Map<Long, long[]> supers = new HashMap<>();
    static final Map<Long, List<Object[]>> fields = new HashMap<>(); // name, type
    static DataInputStream in;
    static long pos;
    static long id() throws IOException { pos += 8; return in.readLong(); }
    static int u4() throws IOException { pos += 4; return in.readInt(); }
    static int u2() throws IOException { pos += 2; return in.readUnsignedShort(); }
    static int u1() throws IOException { pos += 1; return in.readUnsignedByte(); }
    static void skip(long n) throws IOException { pos += n; while (n > 0) n -= in.skip(n); }
    static int size(int t) { return t == 2 ? 8 : t == 4 || t == 8 ? 1 : t == 5 || t == 9 ? 2 : t == 6 || t == 10 ? 4 : 8; }
    static String cls(long c) { return classNames.getOrDefault(c, "?"); }

    interface Visitor {
        void instance(long id, long cls, byte[] data);
        void array(long id, long cls, int n, long[] elems);
        void statics(long cls, String name, long value);
    }

    static void walk(String file, Visitor v) throws IOException {
        in = new DataInputStream(new BufferedInputStream(new FileInputStream(file), 1 << 22));
        pos = 0;
        while (u1() != 0) { }
        u4(); skip(8);
        while (true) {
            int tag;
            try { tag = u1(); } catch (EOFException e) { break; }
            u4();
            long len = u4() & 0xffffffffL;
            if (tag == 1) { long k = id(); byte[] b = new byte[(int) len - 8]; in.readFully(b); pos += b.length; utf.put(k, new String(b, "UTF-8")); }
            else if (tag == 2) { u4(); long c = id(); u4(); classNames.put(c, utf.get(id())); }
            else if (tag == 0x0C || tag == 0x1C) {
                long end = pos + len;
                while (pos < end) sub(v);
            } else skip(len);
        }
        in.close();
    }

    static void sub(Visitor v) throws IOException {
        int t = u1();
        switch (t) {
            case 0xFF, 0x05, 0x07 -> skip(8);
            case 0x01 -> skip(16);
            case 0x02, 0x03, 0x08 -> skip(16);
            case 0x04, 0x06 -> skip(12);
            case 0x20 -> {
                long c = id(); u4(); long sup = id(); skip(40); u4();
                supers.put(c, new long[] {sup});
                int n = u2();
                for (int i = 0; i < n; i++) { u2(); int ty = u1(); skip(size(ty)); }
                n = u2();
                for (int i = 0; i < n; i++) {
                    long name = id(); int ty = u1();
                    if (ty == 2) v.statics(c, utf.get(name), id()); else skip(size(ty));
                }
                n = u2();
                List<Object[]> fs = new ArrayList<>();
                for (int i = 0; i < n; i++) { long name = id(); fs.add(new Object[] {utf.get(name), u1()}); }
                fields.put(c, fs);
            }
            case 0x21 -> {
                long o = id(); u4(); long c = id(); int l = u4();
                byte[] d = new byte[l]; in.readFully(d); pos += l;
                v.instance(o, c, d);
            }
            case 0x22 -> {
                long o = id(); u4(); int n = u4(); long c = id();
                long[] e = new long[n];
                for (int i = 0; i < n; i++) e[i] = id();
                v.array(o, c, n, e);
            }
            case 0x23 -> { id(); u4(); int n = u4(); int ty = u1(); skip((long) n * size(ty)); }
            default -> throw new IOException("tag " + t);
        }
    }

    static void top(String title, Map<String, Integer> m) {
        StringBuilder sb = new StringBuilder(title).append(':');
        m.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12)
            .forEach(e -> sb.append("%0A").append(e.getValue()).append("  ").append(e.getKey()));
        System.out.println("::notice title=REF::" + sb);
    }

    public static void main(String[] args) throws IOException {
        Map<Long, long[]> samples = new LinkedHashMap<>();
        walk(args[0], new Visitor() {
            public void instance(long id, long c, byte[] d) { }
            public void statics(long c, String n, long x) { }
            public void array(long id, long c, int n, long[] e) {
                if (n == 32 && "[Ljava/lang/Object;".equals(cls(c))
                        && Math.floorMod(Long.hashCode(id * 0x9E3779B97F4A7C15L), 4000) == 0 && samples.size() < 20000) samples.put(id, e);
            }
        });
        Map<Long, String> kind = new HashMap<>();
        for (long[] e : samples.values()) for (long x : e) kind.put(x, "null");
        Map<Long, long[]> children = new HashMap<>();
        Map<String, Integer> referrers = new HashMap<>();
        walk(args[0], new Visitor() {
            public void instance(long id, long c, byte[] d) {
                if (kind.containsKey(id)) kind.put(id, cls(c));
                java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(d);
                for (long k = c; k != 0; k = supers.containsKey(k) ? supers.get(k)[0] : 0) {
                    for (Object[] f : fields.getOrDefault(k, List.of())) {
                        int ty = (Integer) f[1];
                        if (ty == 2) { if (samples.containsKey(b.getLong())) referrers.merge(cls(c) + "." + f[0], 1, Integer::sum); }
                        else b.position(b.position() + size(ty));
                    }
                }
            }
            public void array(long id, long c, int n, long[] e) {
                if (kind.containsKey(id)) { kind.put(id, cls(c) + " len=" + n); if (n == 32) children.put(id, e); }
                for (int i = 0; i < n; i++) if (samples.containsKey(e[i])) referrers.merge(cls(c) + " len=" + n + " slot=" + i, 1, Integer::sum);
            }
            public void statics(long c, String n, long x) { if (samples.containsKey(x)) referrers.merge("static " + cls(c) + "." + n, 1, Integer::sum); }
        });
        for (long c : classNames.keySet()) if (kind.containsKey(c)) kind.put(c, "Class " + cls(c));
        kind.put(0L, "null");
        Map<String, Integer> shapes = new HashMap<>(), weight = new HashMap<>();
        for (long[] e : samples.values()) {
            StringBuilder sig = new StringBuilder();
            String prev = null; int run = 0;
            for (int i = 0; i <= 32; i++) {
                String k = i < 32 ? kind.getOrDefault(e[i], "?") : null;
                if (k != null) weight.merge(k, 1, Integer::sum);
                if (Objects.equals(k, prev)) { run++; continue; }
                if (prev != null) sig.append(run).append('x').append(prev.substring(prev.lastIndexOf('/') + 1)).append(", ");
                prev = k; run = 1;
            }
            shapes.merge(sig.toString(), 1, Integer::sum);
        }
        top("samples=" + samples.size() + " element kinds by weight", weight);
        top("slot shapes", shapes);
        top("referrers", referrers);
        int shown = 0;
        for (long[] first : samples.values()) {
            StringBuilder sb = new StringBuilder("chain");
            long[] a = first;
            for (int depth = 0; depth < 6 && a != null; depth++) {
                Set<Long> distinct = new HashSet<>();
                for (long x : a) distinct.add(x);
                sb.append("%0Adepth ").append(depth).append(" distinct=").append(distinct.size()).append(" [0]=").append(kind.getOrDefault(a[0], "?"))
                    .append(" [1]=").append(kind.getOrDefault(a[1], "?")).append(" [31]=").append(kind.getOrDefault(a[31], "?"));
                long[] next = null;
                for (long x : a) if (children.containsKey(x)) { next = children.get(x); break; }
                a = next;
            }
            System.out.println("::notice title=CHAIN::" + sb);
            if (++shown == 5) break;
        }
    }
}
