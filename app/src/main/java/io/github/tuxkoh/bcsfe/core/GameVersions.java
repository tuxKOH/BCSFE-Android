package io.github.tuxkoh.bcsfe.core;

/** Shared save layout, bounded by the verified regional BCData revisions. */
public final class GameVersions {
    private GameVersions() {}

    public static int latest(SaveDocument.Region region) {
        if (region == null) throw new IllegalArgumentException("Missing region");
        return UpstreamGameData.forRegion(region).version;
    }

    public static int latestSaveVersion(SaveDocument.Region region) {
        if (region == null) throw new IllegalArgumentException("Missing region");
        return UpstreamGameData.forRegion(region).saveVersion;
    }

    public static boolean singleRareTicketTrade(SaveDocument.Region region, int version) {
        return region == SaveDocument.Region.JP && version >= 160100;
    }

    public static boolean supported(SaveDocument.Region region, int version) {
        int series=version/100;
        return version >= 150500 && version <= latestSaveVersion(region)
                && (region == SaveDocument.Region.JP || version <= 150701 || version >= 160000)
                && ((series>=1505 && series<=1507) || (series==1600 && version<=160003)
                        || version==160100 || version==160101);
    }

    /** The oldest option is 1. New versions are prepended to the displayed list. */
    public static int conversionById(SaveDocument.Region region, int id) {
        int[] targets = conversionTargets(region);
        if (id < 1 || id > targets.length) throw new IllegalArgumentException("Invalid version option");
        return targets[targets.length-id];
    }

    public static int[] conversionTargets(SaveDocument.Region region) {
        int[] candidates={160100,160003,160002,160001,160000,150704,150703,150702,150701,150700,150601,150600,150501,150500,
                150400,150300,150200,150100,150000,140700,140500,140300,140000};
        int latest=latestSaveVersion(region);
        return java.util.stream.IntStream.concat(java.util.stream.IntStream.of(latest),
                java.util.Arrays.stream(candidates).filter(version -> version < latest)
                        // International 15.7.1 used the 15.7.0 header.
                        .filter(version -> region == SaveDocument.Region.JP || version <= 150700
                                || version >= 160000)).toArray();
    }
}
