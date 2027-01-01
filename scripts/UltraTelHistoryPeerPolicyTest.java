package org.telegram.messenger;

public final class UltraTelHistoryPeerPolicyTest {
    static int tests;
    static void check(boolean ok,String name) {
        if(!ok)throw new AssertionError(name);
        tests++;
    }
    static boolean allows(boolean d,boolean dt,boolean u,boolean s,boolean c,boolean cp,boolean p,boolean pp) {
        return UltraTelHistoryPeerPolicy.allows(d,dt,u,s,c,cp,p,pp);
    }
    public static void main(String[] args){
        check(UltraTelHistoryPeerPolicy.isOrdinaryPeer(42,99,false),"private");
        check(UltraTelHistoryPeerPolicy.isOrdinaryPeer(43,99,false),"bot");
        check(!UltraTelHistoryPeerPolicy.isOrdinaryPeer(-42,99,false),"group");
        check(!UltraTelHistoryPeerPolicy.isOrdinaryPeer(42,99,true),"secret");
        check(!UltraTelHistoryPeerPolicy.isOrdinaryPeer(99,99,false),"self");
        check(!UltraTelHistoryPeerPolicy.isOrdinaryPeer(777000,99,false),"service");
        check(!UltraTelHistoryPeerPolicy.isOrdinaryPeer(42,0,false),"logged out");
        check(allows(true,false,true,false,false,false,true,false),"cold private cache, stored full");
        check(allows(true,false,true,false,true,false,false,false),"warm private/bot cache");
        check(allows(true,false,true,false,true,false,true,false),"both sources");
        check(!allows(true,false,true,false,false,false,false,false),"unknown full info");
        check(!allows(true,false,true,false,true,true,true,false),"cached protection");
        check(!allows(true,false,true,false,true,false,true,true),"stored protection");
        check(!allows(true,true,true,false,true,false,true,false),"dialog TTL");
        check(!allows(false,false,true,false,true,false,true,false),"unknown dialog");
        check(!allows(true,false,false,false,true,false,true,false),"unknown user");
        check(!allows(true,false,true,true,true,false,true,false),"support");
        check(UltraTelHistoryPeerPolicy.mayRequestLookup(false,false,false),"cold UI can request validated storage");
        check(!UltraTelHistoryPeerPolicy.mayRequestLookup(true,false,false),"UI TTL");
        check(!UltraTelHistoryPeerPolicy.mayRequestLookup(false,false,true),"UI protected");
        System.out.println("Peer policy: "+tests+" regression cases passed");
    }
}
