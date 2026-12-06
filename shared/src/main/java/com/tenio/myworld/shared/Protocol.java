package com.tenio.myworld.shared;

/** Command IDs for the demo transport. */
public final class Protocol {

    /** Initial guest session envelope. */
    public static final byte LOGIN = 1;
    /** Movement, interaction and world snapshot request. */
    public static final byte INPUT = 2;
    /** Authoritative snapshot or recovery status. */
    public static final byte STATE = 3;
    /** Presence request issued on the dedicated map connection. */
    public static final byte MAP = 4;
    /** Availability bitmask response. */
    public static final byte STATUS = 5;

    private Protocol() {
    }
}
