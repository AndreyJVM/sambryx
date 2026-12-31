package mari.samba.infra;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import mari.samba.core.SambaCommandException;

/** Continue draining the SSH channel, but never return a truncated result. */
final class LimitedOutput extends OutputStream {
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();
    private final int limit;
    private boolean overflow;

    LimitedOutput(int limit) {
        this.limit = limit;
    }

    @Override
    public synchronized void write(int value) {
        if (data.size() < limit) data.write(value);
        else overflow = true;
    }

    @Override
    public synchronized void write(byte[] bytes, int offset, int length) {
        java.util.Objects.checkFromIndexSize(offset, length, bytes.length);
        int accepted = Math.min(length, limit - data.size());
        data.write(bytes, offset, accepted);
        if (length > accepted) overflow = true;
    }

    synchronized String text() {
        if (overflow)
            throw new SambaCommandException(
                    "SSH output exceeded " + limit + " bytes. Check remote state before retrying.");
        return data.toString(StandardCharsets.UTF_8);
    }
}
