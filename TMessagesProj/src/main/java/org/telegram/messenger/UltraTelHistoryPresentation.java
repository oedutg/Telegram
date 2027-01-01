package org.telegram.messenger;

import java.util.Locale;

/** Pure layout policy for archived ordinary media, without any network or storage access. */
public final class UltraTelHistoryPresentation {
    public static final int DOCUMENT=0, PHOTO=1, VIDEO=2;
    private UltraTelHistoryPresentation() {}
    public static int kind(String mime) {
        String normalized=mime==null?"":mime.toLowerCase(Locale.ROOT);
        if(normalized.startsWith("video/"))return VIDEO;
        if(normalized.startsWith("image/") && !normalized.contains("svg"))return PHOTO;
        return DOCUMENT;
    }
    public static int previewHeight(int width,int height,int tileWidth) {
        if(width<=0 || height<=0)return Math.max(1,(int)(tileWidth*.66));
        return Math.max((int)(tileWidth*.56),Math.min((int)(tileWidth*1.15),
            (int)Math.round((double)tileWidth*height/width)));
    }
    public static int sampleSize(int width,int height) {
        long max=Math.max(width,height);
        int sample=1;
        while(max/sample>512 && sample<(1<<22))sample*=2;
        return sample;
    }
    public static String duration(int seconds) {
        if(seconds<=0)return "";
        int hours=seconds/3600,minutes=(seconds%3600)/60,remaining=seconds%60;
        return hours>0?String.format(Locale.ROOT,"%d:%02d:%02d",hours,minutes,remaining):
            String.format(Locale.ROOT,"%d:%02d",minutes,remaining);
    }
}
