package org.telegram.messenger;

/** Pure admission policy shared by in-memory and storage-queue history checks. */
final class UltraTelHistoryPeerPolicy {
    private UltraTelHistoryPeerPolicy() {}
    static boolean isOrdinaryPeer(long dialogId,long owner,boolean encrypted) {
        return dialogId>0 && !encrypted && dialogId!=777000 && dialogId!=owner && owner>0;
    }
    static boolean mayRequestLookup(boolean dialogProtected,boolean support,boolean fullProtected) {
        return !dialogProtected && !support && !fullProtected;
    }
    static boolean allows(boolean dialogKnown,boolean dialogProtected,boolean userKnown,boolean support,
                          boolean cachedFullKnown,boolean cachedProtected,boolean storedFullKnown,boolean storedProtected) {
        return dialogKnown && !dialogProtected && userKnown && !support &&
            (cachedFullKnown || storedFullKnown) && !cachedProtected && !storedProtected;
    }
}
