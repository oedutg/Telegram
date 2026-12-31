package org.telegram.ui.Cells;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UltraTelMessageHistory;

/** Local-only bubble. No Telegram MessageObject, automatic media loading, or message actions. */
public final class UltraTelDeletedMessageCell extends FrameLayout {
    private final LinearLayout bubble;
    private final TextView body, attachment, time;
    public UltraTelDeletedMessageCell(Context context) {
        super(context);
        bubble = new LinearLayout(context);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(6), AndroidUtilities.dp(10), AndroidUtilities.dp(5));
        addView(bubble, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.LEFT));
        attachment = new TextView(context);
        attachment.setTextSize(14);
        bubble.addView(attachment, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        body = new TextView(context);
        body.setIncludeFontPadding(false);
        bubble.addView(body, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        time = new TextView(context);
        time.setGravity(Gravity.RIGHT);
        time.setIncludeFontPadding(false);
        bubble.addView(time, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        setClickable(false);
        setLongClickable(false);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int max = Math.max(AndroidUtilities.dp(64), (int)(View.MeasureSpec.getSize(widthSpec)*.78f)-AndroidUtilities.dp(20));
        body.setMaxWidth(max);
        attachment.setMaxWidth(max);
        super.onMeasure(widthSpec, heightSpec);
    }

    private SpannableStringBuilder timestamp(UltraTelMessageHistory.Entry entry, int deleted) {
        SpannableStringBuilder time = new SpannableStringBuilder("\u200b ");
        Drawable icon = getContext().getDrawable(R.drawable.msg_delete);
        if (icon != null) {
            icon=icon.mutate();
            icon.setTint(deleted);
            icon.setBounds(0,0,AndroidUtilities.dp(12),AndroidUtilities.dp(12));
            time.setSpan(new ImageSpan(icon,ImageSpan.ALIGN_BASELINE),0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        time.append(LocaleController.getInstance().getFormatterDay().format(entry.sentAt*1000L));
        time.setSpan(new AbsoluteSizeSpan(11,true),0,time.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        time.setSpan(new ForegroundColorSpan(deleted),0,time.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return time;
    }

    public void bind(UltraTelMessageHistory.Entry entry,int bg,int foreground,int deleted,Runnable open) {
        attachment.setOnClickListener(null);
        attachment.setClickable(false);
        attachment.setText("");
        body.setText("");
        time.setText("");
        setContentDescription(null);
        if (entry==null || entry.sentAt<=0) {
            bubble.setVisibility(View.INVISIBLE);
            return;
        }
        bubble.setVisibility(View.VISIBLE);
        int near=AndroidUtilities.dp(8), far=AndroidUtilities.dp(44), vert=AndroidUtilities.dp(2);
        setPadding(entry.outgoing?far:near,vert,entry.outgoing?near:far,vert);
        FrameLayout.LayoutParams params=(FrameLayout.LayoutParams)bubble.getLayoutParams();
        params.gravity=entry.outgoing?Gravity.RIGHT:Gravity.LEFT;
        bubble.setLayoutParams(params);
        GradientDrawable shape=new GradientDrawable();
        float r=AndroidUtilities.dp(15), tail=AndroidUtilities.dp(4);
        shape.setCornerRadii(entry.outgoing?new float[]{r,r,r,r,tail,tail,r,r}:new float[]{r,r,r,r,r,r,tail,tail});
        shape.setColor(bg);
        bubble.setBackground(shape);
        body.setTextSize(SharedConfig.fontSize);
        body.setTextColor(foreground);
        attachment.setTextColor(foreground);
        SpannableStringBuilder stamp=timestamp(entry,deleted);
        boolean media=!entry.mediaName.isEmpty();
        attachment.setVisibility(media?View.VISIBLE:View.GONE);
        if (media) {
            String name=entry.mediaName;
            if(entry.hasMedia())name+=" ("+AndroidUtilities.formatFileSize(entry.mediaBytes)+")";
            if(open!=null && (entry.hasMedia() || entry.hasReference())) {
                name+="\n"+LocaleController.getString(entry.hasMedia()?R.string.Open:R.string.AccActionDownload);
                attachment.setOnClickListener(v -> open.run());
                attachment.setClickable(true);
            }
            attachment.setText("📎 "+name);
            body.setVisibility(entry.text.isEmpty()?View.GONE:View.VISIBLE);
            body.setText(entry.text);
            time.setVisibility(View.VISIBLE);
            time.setText(stamp);
        } else {
            body.setVisibility(View.VISIBLE);
            time.setVisibility(View.GONE);
            SpannableStringBuilder display=new SpannableStringBuilder(entry.text);
            display.append("  ").append(stamp);
            body.setText(display);
        }
        setContentDescription(entry.text+" "+LocaleController.getString(R.string.UltraTelHistoryDeleted)+" "+LocaleController.getInstance().getFormatterDay().format(entry.sentAt*1000L));
    }
}