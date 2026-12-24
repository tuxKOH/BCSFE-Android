package io.github.tuxkoh.bcsfe.core;

import java.io.ByteArrayOutputStream;

/** Native records after the 15.3 marker, absent from the legacy bundled templates.
 * Verified against JP 16.0.1/16.0.3 and TW 15.7.0/16.0.0 native serializers.
 * Defaults contain no account identifiers, device values or timestamps.
 */
final class ModernSaveTail {
    private ModernSaveTail() {}

    static byte[] emptyContinuation(SaveDocument.Region region, int version) {
        if (!GameVersions.supported(region, version))
            throw new IllegalArgumentException("Unverified modern save trailer version");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // Markers terminate records. After marker 15.3 comes 15.4's boolean,
        // int, double and boolean; these are scalar fields, not a string.
        zeros(out, 14);
        integer(out, 150400);
        if (version < 150600) return out.toByteArray();
        integer(out, 0); // int list
        integer(out, 0); // int -> int dictionary
        // 15.6's compact chapters have four stars and twelve stages; 16.0
        // expands the initial chapter set from one to five. Each star has three
        // progress flags, a short count and short clear counts. Native 70c570.
        int chapters = version >= 160000 ? 5 : 1;
        shortValue(out, chapters);
        for (int chapter = 0; chapter < chapters; chapter++) {
            out.write(0); out.write(4);
            for (int star = 0; star < 4; star++) {
                zeros(out, 3); shortValue(out, 12); zeros(out, 24);
            }
        }
        integer(out, 0); integer(out, 0); // two variable dictionaries
        out.write(0);
        shortValue(out, 1); shortValue(out, 0);
        integer(out, 0); shortValue(out, 0); shortValue(out, 0);
        integer(out, 150600);
        if (version >= 150700) {
            zeros(out, version >= 160000 && region == SaveDocument.Region.JP ? 21 : 16);
            integer(out, 150700);
        }
        if (version >= 160000) {
            zeros(out, region == SaveDocument.Region.JP ? 23 : 27);
            integer(out, 160000);
        }
        if (version >= 160003) {
            // JP 16.0.3 adds two short-counted int lists (native 0x6b1448).
            shortValue(out, 0); shortValue(out, 0);
            integer(out, 160003);
        }
        return out.toByteArray();
    }

    private static byte[] international160000Defaults(boolean needs157Record) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (needs157Record) {
            zeros(out, 16);
            integer(out, 150700);
        }
        zeros(out, 27); // Empty map/list records, flags and final double.
        integer(out, 160000);
        return out.toByteArray();
    }

    /** A complete international 15.7 save keeps its compact chapters and gains the 16.0 record. */
    static byte[] international160000Upgrade(byte[] data, int end, int source, SaveDocument.Region region) {
        if (end >= 4 && integerAt(data, end - 4) == 160000) return null;
        if (source >= 150700 && end >= 24 && integerAt(data, end - 24) == 150600
                && integerAt(data, end - 4) == 150700) return international160000Defaults(false);
        if (source >= 150600 && source < 150700 && end >= 4 && integerAt(data, end - 4) == 150600) {
            return international160000Defaults(true);
        }
        if (source < 150600 && end >= 22 && integerAt(data, end - 22) == 150300
                && integerAt(data, end - 4) == 150400) {
            byte[] defaults = emptyContinuation(region, 160000);
            return java.util.Arrays.copyOfRange(defaults, 18, defaults.length);
        }
        throw new UnsupportedOperationException("Unverified international trailer for 16.0 conversion");
    }

    static byte[] version160003Defaults() {
        return new byte[]{0, 0, 0, 0, 3, 0x71, 2, 0};
    }

    static boolean hasCompatible16Tail(byte[] bytes, int end, SaveDocument.Region region) {
        int terminal = integerAt(bytes, end - 4);
        if (terminal != 160000 && terminal != 160003) return true;
        int recordSize = region == SaveDocument.Region.JP ? 21 : 16;
        int matches = 0;
        for (int start = 4; start <= end - 29; start++) {
            if (integerAt(bytes, start) != 150600) continue;
            if (integerAt(bytes, start + 20) == 150700 || integerAt(bytes, start + 25) == 150700) {
                if (integerAt(bytes, start + 4 + recordSize) != 150700) return false;
                matches++;
            }
        }
        return matches == 1;
    }

    /** Validate the terminal record, including nonempty lists; reject ambiguous anchors. */
    static boolean hasVersion160003Record(byte[] bytes, int end) {
        if (end < 12 || integerAt(bytes, end - 4) != 160003) return false;
        int matches = 0;
        for (int start = Math.max(0, end - 262148); start <= end - 12; start++) {
            if (integerAt(bytes, start) != 160000) continue;
            int first = shortAt(bytes, start + 4);
            if (first > 32767) continue;
            int secondOffset = start + 6 + first * 4;
            if (secondOffset > end - 6) continue;
            int second = shortAt(bytes, secondOffset);
            if (second <= 32767 && secondOffset + 2 + second * 4 == end - 4) matches++;
        }
        if (matches > 1) throw new IllegalStateException("Ambiguous 16.0.3 save trailer");
        return matches == 1;
    }

    private static int shortAt(byte[] bytes, int offset) {
        return (bytes[offset] & 255) | ((bytes[offset + 1] & 255) << 8);
    }
    private static int integerAt(byte[] bytes, int offset) {
        return shortAt(bytes, offset) | (shortAt(bytes, offset + 2) << 16);
    }

    private static void zeros(ByteArrayOutputStream out, int count) {
        for (int i = 0; i < count; i++) out.write(0);
    }
    private static void shortValue(ByteArrayOutputStream out, int value) {
        out.write(value & 255); out.write((value >>> 8) & 255);
    }
    private static void integer(ByteArrayOutputStream out, int value) {
        shortValue(out, value); shortValue(out, value >>> 16);
    }
}
