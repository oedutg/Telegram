package org.telegram.messenger;

import java.util.Calendar;

/** Stateless mapping for the local-only chat archive, independent of Telegram's model. */
public final class UltraTelHistoryPlacement {
    private UltraTelHistoryPlacement() {}
    /** IDs > 0 are real loaded messages, all other entries are native auxiliary rows.
     * Return insertion index (before this native row), or -1 outside loaded interval. */
    public static int anchor(int[] ids,int[] dates,long[] groups,int messageId,int sentAt,
                             boolean newerEnd,boolean olderEnd) {
        if(messageId<=0 || sentAt<=0)return -1;
        int newest=0,oldest=0,newer=-1,at=ids.length;
        for(int i=0;i<ids.length;i++) {
            int id=ids[i];
            if(id<=0)continue;
            if(newest==0)newest=id;
            oldest=id;
            if(id==messageId)return -1;
            if(id>messageId)newer=i;
            else if(at==ids.length)at=i;
        }
        if(newest==0 && (!newerEnd || !olderEnd))return -1;
        if(newest!=0 && ((messageId>newest && !newerEnd)||(messageId<oldest && !olderEnd)))return -1;
        if(newer>=0 && at>newer+1) {
            Calendar sent=Calendar.getInstance(),prev=Calendar.getInstance();
            sent.setTimeInMillis(sentAt*1000L);
            prev.setTimeInMillis(dates[newer]*1000L);
            if(sent.get(Calendar.YEAR)==prev.get(Calendar.YEAR) &&
                sent.get(Calendar.DAY_OF_YEAR)==prev.get(Calendar.DAY_OF_YEAR))at=newer+1;
        }
        if(at>0 && at<ids.length && groups[at]!=0)while(at>0 && groups[at-1]==groups[at])at--;
        return at;
    }
}