package org.telegram.messenger;

/** Native client streaming preference decision, separate from reference and archive validation. */
final class UltraTelHistoryStreamPolicy {
    private UltraTelHistoryStreamPolicy() {}
    static boolean canStream(boolean enabled,boolean all,Boolean supports,boolean mkv,String mime) {
        if(!enabled || mime==null || !mime.startsWith("video/"))return false;
        return all || (supports!=null ? supports : mkv && "video/x-matroska".equals(mime));
    }
}
