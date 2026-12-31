package vad.dashing.rootsvc.daemon;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import vad.dashing.rootsvc.client.PmListParser;
import vad.dashing.rootsvc.client.RootSvcProtocol;

/** Resolves package names for a uid via {@code pm list packages -U}, with a short TTL cache. */
public final class PeerPackages {
    private static final ConcurrentHashMap<Integer, CacheEntry> CACHE =
            new ConcurrentHashMap<Integer, CacheEntry>();

    private PeerPackages() {
    }

    public static List<String> forUid(int uid) {
        Lookup lookup = lookupUid(uid);
        return lookup.packages;
    }

    public static Lookup lookupUid(int uid) {
        if (uid < 0) {
            return Lookup.ok(Collections.<String>emptyList());
        }
        long now = System.currentTimeMillis();
        CacheEntry cached = CACHE.get(Integer.valueOf(uid));
        if (cached != null && now - cached.atMs < RootSvcProtocol.PEER_CACHE_TTL_MS) {
            return Lookup.ok(cached.packages);
        }
        List<String> looked = lookup(uid);
        if (looked == null) {
            return Lookup.pmFailed();
        }
        List<String> frozen = Collections.unmodifiableList(new ArrayList<String>(looked));
        CACHE.put(Integer.valueOf(uid), new CacheEntry(frozen, now));
        return Lookup.ok(frozen);
    }

    /** Drop cached packages for {@code uid} (e.g. after an unexpected allowlist miss). */
    public static void invalidate(int uid) {
        CACHE.remove(Integer.valueOf(uid));
    }

    public static void clearCache() {
        CACHE.clear();
    }

    /** @return packages, or {@code null} when {@code pm} itself failed */
    private static List<String> lookup(int uid) {
        String text = PmProbe.listPackagesWithUid();
        if (text == null) {
            return null;
        }
        if (text.indexOf("package:") < 0 && !PmProbe.androidReady()) {
            return null;
        }
        return PmListParser.forUid(text, uid);
    }

    public static final class Lookup {
        public final List<String> packages;
        public final boolean pmFailed;

        private Lookup(List<String> packages, boolean pmFailed) {
            this.packages = packages;
            this.pmFailed = pmFailed;
        }

        static Lookup ok(List<String> packages) {
            return new Lookup(packages, false);
        }

        static Lookup pmFailed() {
            return new Lookup(Collections.<String>emptyList(), true);
        }
    }

    private static final class CacheEntry {
        final List<String> packages;
        final long atMs;

        CacheEntry(List<String> packages, long atMs) {
            this.packages = packages;
            this.atMs = atMs;
        }
    }
}
