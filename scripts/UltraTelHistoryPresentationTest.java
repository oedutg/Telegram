package org.telegram.messenger;
public final class UltraTelHistoryPresentationTest {
    private static int count;
    private static void check(boolean ok) {
        count++;if(!ok)throw new AssertionError("case "+count);
    }
    public static void main(String[] args) {
        check(UltraTelHistoryPresentation.kind("video/mp4")==UltraTelHistoryPresentation.VIDEO);
        check(UltraTelHistoryPresentation.kind("VIDEO/WEBM")==UltraTelHistoryPresentation.VIDEO);
        check(UltraTelHistoryPresentation.kind("image/jpeg")==UltraTelHistoryPresentation.PHOTO);
        check(UltraTelHistoryPresentation.kind("application/pdf")==UltraTelHistoryPresentation.DOCUMENT);
        check(UltraTelHistoryPresentation.kind("image/svg+xml")==UltraTelHistoryPresentation.DOCUMENT);
        check(UltraTelHistoryPresentation.kind(null)==UltraTelHistoryPresentation.DOCUMENT);
        check(UltraTelHistoryPresentation.previewHeight(1920,1080,220)==124);
        check(UltraTelHistoryPresentation.previewHeight(1080,1920,220)==252);
        check(UltraTelHistoryPresentation.previewHeight(0,0,220)==145);
        check(UltraTelHistoryPresentation.sampleSize(4096,2160)==8);
        check(UltraTelHistoryPresentation.sampleSize(512,512)==1);
        check(UltraTelHistoryPresentation.sampleSize(513,1)==2);
        check(UltraTelHistoryPresentation.duration(0).isEmpty());
        check(UltraTelHistoryPresentation.duration(65).equals("1:05"));
        check(UltraTelHistoryPresentation.duration(3661).equals("1:01:01"));
        System.out.println("Media presentation: "+count+" cases passed.");
    }
}
