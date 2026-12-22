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
    static Set<Long> prims = new HashSet<>();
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
            case 0x23 -> {
                long o = id(); u4(); int n = u4(); int ty = u1();
                if (ty == 8 && prims.contains(o)) { byte[] d = new byte[n]; in.readFully(d); pos += n; bytes.put(o, d); }
                else skip((long) n * size(ty));
            }
            default -> throw new IOException("tag " + t);
        }
    }

    static void top(String title, Map<String, Integer> m) {
        StringBuilder sb = new StringBuilder(title).append(':');
        m.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12)
            .forEach(e -> sb.append("%0A").append(e.getValue()).append("  ").append(e.getKey()));
        System.out.println("::notice title=REF::" + sb);
    }

    static final Map<Long, String> objClass = new HashMap<>();
    static final Map<Long, LinkedHashMap<String, Object>> objFields = new HashMap<>();
    static final Map<Long, byte[]> bytes = new HashMap<>();

    static String render(Object v, int depth) {
        if (!(v instanceof Ref r)) return String.valueOf(v);
        if (r.id == 0) return "null";
        String c = objClass.get(r.id);
        if (c == null) return "…";
        LinkedHashMap<String, Object> f = objFields.get(r.id);
        String shortName = c.substring(c.lastIndexOf('/') + 1);
        if (c.equals("java/lang/String")) {
            Object a = f.get("value");
            byte[] b = a instanceof Ref x ? bytes.get(x.id) : null;
            return b == null ? "\"?\"" : "\"" + new String(b) + "\"";
        }
        if (shortName.equals("Name")) return render(f.values().iterator().next(), depth);
        if (depth <= 0) return shortName;
        StringBuilder sb = new StringBuilder(shortName).append('{');
        for (var e : f.entrySet()) {
            String k = e.getKey();
            if (k.matches("condition|effect|variable|operation|type|identifier|symbol|fir|name|source|startOffset|endOffset|callableName|callableId|dispatchReceiver|originalType|lookupTag|classId|shortClassName|relativeClassName|shortName|asString|fqName"))
                sb.append(k).append('=').append(render(e.getValue(), depth - 1)).append(' ');
        }
        return sb.append('}').toString();
    }

    record Ref(long id) { }

    public static void main(String[] args) throws IOException {
        Map<Long, long[]> samples = new LinkedHashMap<>();
        Map<Integer, Integer> sizes = new TreeMap<>(Collections.reverseOrder());
        walk(args[0], new Visitor() {
            public void instance(long id, long c, byte[] d) {
                if (cls(c).endsWith("/PersistentVector")) {
                    java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(d);
                    for (long k = c; k != 0; k = supers.containsKey(k) ? supers.get(k)[0] : 0)
                        for (Object[] f : fields.getOrDefault(k, List.of())) {
                            int ty = (Integer) f[1];
                            if (f[0].equals("size")) { int n = b.getInt(); sizes.merge(Integer.highestOneBit(Math.max(n, 1)), 1, Integer::sum); }
                            else b.position(b.position() + size(ty));
                        }
                }
            }
            public void statics(long c, String n, long x) { }
            public void array(long id, long c, int n, long[] e) {
                if (n == 32 && "[Ljava/lang/Object;".equals(cls(c))
                        && Math.floorMod(Long.hashCode(id * 0x9E3779B97F4A7C15L), 4000) == 0 && samples.size() < 20000) samples.put(id, e);
            }
        });
        Map<String, Integer> sizeText = new LinkedHashMap<>();
        for (var e : sizes.entrySet()) sizeText.put("size>=" + e.getKey(), e.getValue());
        StringBuilder sz = new StringBuilder("PersistentVector sizes:");
        sizeText.forEach((k, v) -> sz.append("%0A").append(k).append(": ").append(v));
        System.out.println("::notice title=SIZES::" + sz);

        Map<Long, Integer> weight = new HashMap<>();
        for (long[] e : samples.values()) for (long x : e) weight.merge(x, 1, Integer::sum);
        List<Long> heavy = weight.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(40).map(Map.Entry::getKey).toList();
        Set<Long> want = new HashSet<>(heavy);
        for (int level = 0; level < 10 && !want.isEmpty(); level++) {
            Set<Long> targets = want, next = new HashSet<>();
            walk(args[0], new Visitor() {
                public void statics(long c, String n, long x) { }
                public void array(long id, long c, int n, long[] e) { }
                public void instance(long id, long c, byte[] d) {
                    if (!targets.contains(id)) return;
                    objClass.put(id, cls(c));
                    LinkedHashMap<String, Object> m = new LinkedHashMap<>();
                    java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(d);
                    for (long k = c; k != 0; k = supers.containsKey(k) ? supers.get(k)[0] : 0)
                        for (Object[] f : fields.getOrDefault(k, List.of())) {
                            int ty = (Integer) f[1];
                            String name = (String) f[0];
                            if (ty == 2) { long r = b.getLong(); m.put(name, new Ref(r)); if (r != 0 && !objClass.containsKey(r)) next.add(r); }
                            else if (ty == 10) m.put(name, b.getInt());
                            else b.position(b.position() + size(ty));
                        }
                    objFields.put(id, m);
                }
            });
            prims = targets;
            want = next.size() > 200000 ? Set.of() : next;
        }
        Set<Long> arrays = new HashSet<>();
        for (var m : objFields.values()) if (m.get("value") instanceof Ref r) arrays.add(r.id);
        prims = arrays;
        walk(args[0], new Visitor() {
            public void statics(long c, String n, long x) { }
            public void array(long id, long c, int n, long[] e) { }
            public void instance(long id, long c, byte[] d) { }
        });
        System.out.println("::notice title=DISTINCT::distinct elements in samples=" + weight.size());
        StringBuilder out = new StringBuilder();
        int i = 0, chunk = 0;
        for (long x : heavy) {
            out.append(weight.get(x)).append("x ").append(render(new Ref(x), 8)).append("%0A");
            if (++i % 4 == 0) { System.out.println("::notice title=IMPL" + (chunk++) + "::" + out); out.setLength(0); if (chunk == 6) break; }
        }
    }
}
