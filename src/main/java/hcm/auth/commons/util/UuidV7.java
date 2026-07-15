package hcm.auth.commons.util;

import com.github.f4b6a3.uuid.UuidCreator;

import java.util.UUID;

/**
 * UUID v7 helper. RFC 9562 time-ordered UUID. Used as the platform's only PK strategy
 * (see ADR-0001). Wraps {@link UuidCreator#getTimeOrderedEpoch()} so callers don't
 * need to remember the exact factory method.
 */
public final class UuidV7 {

    private UuidV7() {}

    /** Generate a fresh UUID v7. Time-ordered, sortable, RFC 9562. */
    public static UUID create() {
        return UuidCreator.getTimeOrderedEpoch();
    }
}
