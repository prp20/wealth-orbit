package javax.security.sasl;

import java.io.IOException;

/**
 * Minimal stub: Android does not ship {@code javax.security.sasl}, but pgjdbc's
 * SCRAM client references this type. Supabase password auth requires SCRAM.
 */
public class SaslException extends IOException {
    public SaslException() {
        super();
    }

    public SaslException(String detail) {
        super(detail);
    }

    public SaslException(String detail, Throwable ex) {
        super(detail, ex);
    }
}
