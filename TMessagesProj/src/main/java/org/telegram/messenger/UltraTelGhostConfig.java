package org.telegram.messenger;

import android.content.SharedPreferences;

/** Local, opt-in, account-specific visibility options. No identity or secret-chat changes. */
public final class UltraTelGhostConfig {
    public static final int HIDE_READ = 1;
    public static final int HIDE_STORY = 2;
    public static final int HIDE_ONLINE = 4;
    public static final int HIDE_TYPING = 8;
    public static final int AUTO_OFFLINE = 16;
    public static final int ALL = 31;
    private static final String MASK_KEY = "ultratel_ghost_mask_";
    private static final String INTERACT_KEY = "ultratel_ghost_read_interact_";

    private UltraTelGhostConfig() {}

    public static int mask(int account) {
        long user = UserConfig.getInstance(account).getClientUserId();
        return user == 0 ? 0 : prefs(account).getInt(MASK_KEY + user, 0) & ALL;
    }

    public static boolean enabled(int account, int feature) {
        return (mask(account) & feature) == feature;
    }

    public static void setMask(int account, int mask) {
        long user = UserConfig.getInstance(account).getClientUserId();
        if (user != 0) prefs(account).edit().putInt(MASK_KEY + user, mask & ALL).apply();
    }

    public static boolean readOnInteraction(int account) {
        long user = UserConfig.getInstance(account).getClientUserId();
        return user != 0 && prefs(account).getBoolean(INTERACT_KEY + user, true);
    }

    public static void setReadOnInteraction(int account, boolean enabled) {
        long user = UserConfig.getInstance(account).getClientUserId();
        if (user != 0) prefs(account).edit().putBoolean(INTERACT_KEY + user, enabled).apply();
    }

    private static SharedPreferences prefs(int account) {
        return MessagesController.getMainSettings(account);
    }
}
