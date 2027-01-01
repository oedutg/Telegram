package org.telegram.messenger;

public final class UltraTelHistoryStreamPolicyTest {
    private static int cases;
    private static void check(boolean want,boolean enabled,boolean all,Boolean supports,boolean mkv,String mime) {
        boolean got=UltraTelHistoryStreamPolicy.canStream(enabled,all,supports,mkv,mime);
        if(got!=want)throw new AssertionError("stream preference mismatch case "+cases);
        cases++;
    }
    public static void main(String[] args) {
        check(true,true,false,true,false,"video/mp4");
        check(false,false,true,true,true,"video/mp4");
        check(false,true,false,false,false,"video/mp4");
        check(true,true,true,false,false,"video/mp4");
        check(false,true,false,null,false,"video/mp4");
        check(true,true,false,null,true,"video/x-matroska");
        check(false,true,false,false,true,"video/x-matroska");
        check(false,true,true,true,true,"audio/mpeg");
        check(false,true,true,true,true,null);
        check(false,true,false,null,true,"video/webm");
        check(true,true,true,null,false,"video/webm");
        System.out.println("Archive stream preferences: "+cases+" cases passed.");
    }
}
