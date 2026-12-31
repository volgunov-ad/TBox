package vad.dashing.rootsvc.policy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Prefixes each completed line with {@code MM-dd HH:mm:ss.SSS}. Partial writes
 * are buffered until a newline so a stamp is emitted once per line. UTF-8 safe:
 * the stamp is ASCII and payload bytes are forwarded unchanged.
 */
public final class StampedLineStream extends OutputStream {
    private static final Charset UTF8 = Charset.forName("UTF-8");

    public interface Clock {
        long nowMs();
    }

    private final OutputStream out;
    private final Clock clock;
    private final SimpleDateFormat format;
    private final byte[] lineBuf = new byte[4096];
    private int lineLen;
    private boolean atLineStart = true;

    public StampedLineStream(OutputStream out) {
        this(out, new Clock() {
            @Override
            public long nowMs() {
                return System.currentTimeMillis();
            }
        });
    }

    public StampedLineStream(OutputStream out, Clock clock) {
        this.out = out;
        this.clock = clock;
        this.format = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);
    }

    @Override
    public synchronized void write(int b) throws IOException {
        writeByte((byte) b);
    }

    @Override
    public synchronized void write(byte[] b, int off, int len) throws IOException {
        if (b == null) {
            throw new NullPointerException();
        }
        if (off < 0 || len < 0 || off + len > b.length) {
            throw new IndexOutOfBoundsException();
        }
        for (int i = 0; i < len; i++) {
            writeByte(b[off + i]);
        }
    }

    @Override
    public synchronized void flush() throws IOException {
        if (lineLen > 0) {
            emitStampIfNeeded();
            out.write(lineBuf, 0, lineLen);
            lineLen = 0;
            atLineStart = false;
        }
        out.flush();
    }

    @Override
    public void close() throws IOException {
        flush();
        out.close();
    }

    private void writeByte(byte b) throws IOException {
        if (b == (byte) '\n') {
            emitStampIfNeeded();
            if (lineLen > 0) {
                out.write(lineBuf, 0, lineLen);
                lineLen = 0;
            }
            out.write('\n');
            atLineStart = true;
            return;
        }
        if (lineLen >= lineBuf.length) {
            emitStampIfNeeded();
            out.write(lineBuf, 0, lineLen);
            lineLen = 0;
            atLineStart = false;
        }
        lineBuf[lineLen++] = b;
    }

    private void emitStampIfNeeded() throws IOException {
        if (!atLineStart) {
            return;
        }
        String stamp = format.format(new Date(clock.nowMs())) + " ";
        out.write(stamp.getBytes(UTF8));
        atLineStart = false;
    }
}
