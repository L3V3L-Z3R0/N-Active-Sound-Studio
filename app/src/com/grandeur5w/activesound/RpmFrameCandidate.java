package com.grandeur5w.activesound;

/** Diagnostic RPM estimate from the V039 PCAN EMS11 function 0x20.
 * The OEM decoder reads payload bytes 2 and 3 as a little-endian word at 0.25 RPM per count. */
public final class RpmFrameCandidate {
    public static final int FUNCTION = 0x20;
    public final int rawWord;
    public final double candidate;
    public final boolean valid;

    private RpmFrameCandidate(byte[] payload) {
        rawWord = ((payload[3] & 255) << 8) | (payload[2] & 255);
        valid = rawWord != 0xffff && rawWord <= 32000;
        candidate = valid ? rawWord * .25 : Double.NaN;
    }
    public static RpmFrameCandidate decode(int function, byte[] payload) {
        return function == FUNCTION && payload != null && payload.length == 8 ? new RpmFrameCandidate(payload) : null;
    }
}
