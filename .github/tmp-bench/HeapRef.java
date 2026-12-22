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
        Set<Long> set = new HashSet<>();
        Map<String, Integer> lengths = new HashMap<>();
        Set<Long> elems = new HashSet<>();
        walk(args[0], new Visitor() {
            public void instance(long id, long c, byte[] d) { }
            public void statics(long c, String n, long x) { }
            public void array(long id, long c, int n, long[] e) {
                if (!"[Ljava/lang/Object;".equals(cls(c)) || Math.floorMod(Long.hashCode(id * 0x9E3779B97F4A7C15L), 2000) != 0) return;
                set.add(id);
                int nonNull = 0;
                for (long x : e) if (x != 0) { nonNull++; if (elems.size() < 100000) elems.add(x); }
                lengths.merge("len=" + n + " used=" + nonNull, 1, Integer::sum);
            }
        });
        top("sampled " + set.size() + " Object[] (1/2000), shapes", lengths);
        Set<Long> current = set;
        for (int level = 1; level <= 8; level++) {
            Set<Long> targets = current, next = new HashSet<>(), seen = new HashSet<>(set);
            Map<String, Integer> labels = new HashMap<>(), elemClasses = new HashMap<>();
            boolean first = level == 1;
            walk(args[0], new Visitor() {
                void hit(long ref, String label) { labels.merge(label, 1, Integer::sum); if (next.size() < 60000) next.add(ref); }
                public void statics(long c, String n, long x) { if (targets.contains(x)) labels.merge("static " + cls(c) + "." + n, 1, Integer::sum); }
                public void array(long id, long c, int n, long[] e) {
                    if (first && elems.contains(id)) elemClasses.merge(cls(c), 1, Integer::sum);
                    for (int i = 0; i < n; i++) if (targets.contains(e[i])) hit(id, cls(c) + " element");
                }
                public void instance(long id, long c, byte[] d) {
                    if (first && elems.contains(id)) elemClasses.merge(cls(c), 1, Integer::sum);
                    java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(d);
                    for (long k = c; k != 0; k = supers.containsKey(k) ? supers.get(k)[0] : 0) {
                        for (Object[] f : fields.getOrDefault(k, List.of())) {
                            int ty = (Integer) f[1];
                            if (ty == 2) { if (targets.contains(b.getLong())) hit(id, cls(c) + "." + f[0]); }
                            else b.position(b.position() + size(ty));
                        }
                    }
                }
            });
            if (first) top("element classes", elemClasses);
            top("referrers level " + level, labels);
            current = next;
            if (next.isEmpty()) break;
        }
    }
}
