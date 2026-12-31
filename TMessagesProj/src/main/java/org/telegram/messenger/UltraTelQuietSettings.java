package org.telegram.messenger;

/** Account-specific opt-in. Does not modify read receipts, online status or typing. */
public final class UltraTelQuietSettings {
    private static final String KEY = "ultratel_quiet_send_";

    private UltraTelQuietSettings() {}

    public static boolean isEnabled(int account) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        return userId != 0 && MessagesController.getMainSettings(account).getBoolean(KEY + userId, false);
    }

    public static void setEnabled(int account, boolean enabled) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        if (userId != 0) {
            MessagesController.getMainSettings(account).edit().putBoolean(KEY + userId, enabled).apply();
        }
    }

    public static boolean isSilent(int account, long dialogId) {
        return isEnabled(account) || MessagesController.getNotificationsSettings(account).getBoolean("silent_" + dialogId, false);
    }
}
