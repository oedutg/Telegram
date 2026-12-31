package org.telegram.ui.Cells;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UltraTelMessageHistory;

/** Read-only, distinctly marked local archive bubble, not a Telegram MessageObject. */
public final class UltraTelDeletedMessageCell extends FrameLayout {
    private final LinearLayout bubble;
    private final ImageView icon;
    private final TextView label, body, date, attachment;

    public UltraTelDeletedMessageCell(Context context) {
        super(context);
        setPadding(AndroidUtilities.dp(12),AndroidUtilities.dp(3),AndroidUtilities.dp(48),AndroidUtilities.dp(3));
        bubble=new LinearLayout(context); bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(AndroidUtilities.dp(12),AndroidUtilities.dp(8),AndroidUtilities.dp(12),AndroidUtilities.dp(8));
        addView(bubble,new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT,Gravity.LEFT));
        LinearLayout heading=new LinearLayout(context); heading.setGravity(Gravity.CENTER_VERTICAL);
        icon=new ImageView(context); icon.setImageResource(R.drawable.msg_delete);
        heading.addView(icon,new LinearLayout.LayoutParams(AndroidUtilities.dp(18),AndroidUtilities.dp(18)));
        label=new TextView(context); label.setTextSize(12); label.setPadding(AndroidUtilities.dp(6),0,0,0);
        heading.addView(label,new LinearLayout.LayoutParams(0,LayoutParams.WRAP_CONTENT,1));
        bubble.addView(heading,new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
        body=new TextView(context); body.setTextSize(16);
        body.setPadding(0,AndroidUtilities.dp(5),0,0);
        bubble.addView(body,new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
        attachment=new TextView(context); attachment.setTextSize(14);
        attachment.setPadding(0,AndroidUtilities.dp(7),0,AndroidUtilities.dp(5));
        bubble.addView(attachment,new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
        date=new TextView(context); date.setTextSize(11); date.setGravity(Gravity.RIGHT);
        date.setPadding(0,AndroidUtilities.dp(4),0,0);
        bubble.addView(date,new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
        setClickable(false); setLongClickable(false);
    }

    public void bind(UltraTelMessageHistory.Entry entry,int bg,int foreground,int muted,int deleted,Runnable open) {
        attachment.setOnClickListener(null); attachment.setClickable(false);
        if (entry==null) {
            label.setText(""); body.setText(""); attachment.setText(""); date.setText("");
            bubble.setVisibility(View.INVISIBLE); return;
        }
        bubble.setVisibility(View.VISIBLE);
        GradientDrawable shape=new GradientDrawable(); shape.setColor(bg);
        shape.setCornerRadius(AndroidUtilities.dp(15)); bubble.setBackground(shape);
        icon.setColorFilter(deleted); label.setTextColor(deleted);
        label.setText(LocaleController.getString(R.string.UltraTelHistoryDeleted)+" · "+LocaleController.getString(R.string.UltraTelHistoryTitle));
        body.setTextColor(foreground); body.setText(entry.text);
        body.setVisibility(entry.text.isEmpty()?View.GONE:View.VISIBLE);
        date.setTextColor(muted); date.setText(LocaleController.formatDateTime((int)(entry.time/1000),true));
        attachment.setTextColor(foreground); attachment.setVisibility(entry.mediaName.isEmpty()?View.GONE:View.VISIBLE);
        String name=entry.mediaName;
        if (entry.hasMedia()) name+=" ("+AndroidUtilities.formatFileSize(entry.mediaBytes)+")";
        if (open!=null && (entry.hasMedia() || entry.hasReference())) {
            name+="\n"+LocaleController.getString(entry.hasMedia()?R.string.Open:R.string.AccActionDownload);
            attachment.setOnClickListener(v -> open.run());
            attachment.setClickable(true);
        }
        attachment.setText("📎 "+name);
    }
}
