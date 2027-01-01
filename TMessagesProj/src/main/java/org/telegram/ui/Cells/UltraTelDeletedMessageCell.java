package org.telegram.ui.Cells;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.GestureDetector;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.ActionBar.Theme;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.text.TextUtils;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UltraTelMessageHistory;
import org.telegram.messenger.UltraTelHistoryPresentation;

/** Read-only local bubble with media previews. No MessageObject or automatic media transfer. */
public final class UltraTelDeletedMessageCell extends FrameLayout {
    private final LinearLayout bubble;
    private final TextView body, attachment, time, fileDetails, duration;
    private final FrameLayout artwork;
    private final ImageView thumbnail, artworkAction, fileAction;
    private final LinearLayout documentRow;
    private int generation, previewWidth, previewHeight;
    private final int account;
    private final Theme.ResourcesProvider resourcesProvider;
    private ChatMessageCell nativeCell;
    private Runnable nativeOpen, localMenu;
    private final GestureDetector archiveGesture;
    private int gestureGeneration;
    private int dimensionsWidth, dimensionsHeight;
    public UltraTelDeletedMessageCell(Context context, int account, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.account=account;
        this.resourcesProvider=resourcesProvider;
        archiveGesture=new GestureDetector(context,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){gestureGeneration=generation;return true;}
            @Override public boolean onSingleTapUp(MotionEvent e){
                if(gestureGeneration!=generation)return true;
                if(insideNativeMedia(e.getX(),e.getY()))nativeOpen.run();
                else if(localMenu!=null)localMenu.run();
                return true;
            }
            @Override public void onLongPress(MotionEvent e){if(gestureGeneration==generation && localMenu!=null)localMenu.run();}
        });
        bubble = new LinearLayout(context);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(6), AndroidUtilities.dp(10), AndroidUtilities.dp(5));
        addView(bubble, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.LEFT));
        artwork=new FrameLayout(context);
        artwork.setClipToOutline(true);
        bubble.addView(artwork,new LinearLayout.LayoutParams(AndroidUtilities.dp(220),AndroidUtilities.dp(145)));
        thumbnail=new ImageView(context);
        thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artwork.addView(thumbnail,new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT));
        artworkAction=new ImageView(context);
        artworkAction.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        artworkAction.setPadding(AndroidUtilities.dp(12),AndroidUtilities.dp(12),AndroidUtilities.dp(12),AndroidUtilities.dp(12));
        artwork.addView(artworkAction,new FrameLayout.LayoutParams(AndroidUtilities.dp(48),AndroidUtilities.dp(48),Gravity.CENTER));
        duration=new TextView(context);
        duration.setTextSize(11);
        duration.setTextColor(Color.WHITE);
        duration.setPadding(AndroidUtilities.dp(5),AndroidUtilities.dp(2),AndroidUtilities.dp(5),AndroidUtilities.dp(2));
        FrameLayout.LayoutParams durationParams=new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT,Gravity.TOP|Gravity.LEFT);
        durationParams.setMargins(AndroidUtilities.dp(5),AndroidUtilities.dp(5),AndroidUtilities.dp(5),0);
        artwork.addView(duration,durationParams);

        documentRow=new LinearLayout(context);
        documentRow.setGravity(Gravity.CENTER_VERTICAL);
        documentRow.setOrientation(LinearLayout.HORIZONTAL);
        bubble.addView(documentRow,new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT));
        fileAction=new ImageView(context);
        fileAction.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        fileAction.setPadding(AndroidUtilities.dp(10),AndroidUtilities.dp(10),AndroidUtilities.dp(10),AndroidUtilities.dp(10));
        documentRow.addView(fileAction,new LinearLayout.LayoutParams(AndroidUtilities.dp(44),AndroidUtilities.dp(44)));
        LinearLayout fileInfo=new LinearLayout(context);
        fileInfo.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams infoParams=new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT);
        infoParams.setMarginStart(AndroidUtilities.dp(10));
        documentRow.addView(fileInfo,infoParams);
        attachment = new TextView(context);
        attachment.setTextSize(15);
        attachment.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        attachment.setMaxLines(2);
        attachment.setEllipsize(TextUtils.TruncateAt.END);
        fileInfo.addView(attachment,new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT));
        fileDetails=new TextView(context);
        fileDetails.setTextSize(12);
        fileInfo.addView(fileDetails,new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT));
        artwork.setVisibility(View.GONE);
        documentRow.setVisibility(View.GONE);
        body = new TextView(context);
        body.setIncludeFontPadding(false);
        bubble.addView(body, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        time = new TextView(context);
        time.setGravity(Gravity.RIGHT);
        time.setIncludeFontPadding(false);
        LinearLayout.LayoutParams timeParams=new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT);
        timeParams.gravity=Gravity.RIGHT;
        bubble.addView(time,timeParams);
        setClickable(false);
        setLongClickable(false);
    }

    private void clearNative() {
        nativeOpen=null;
        if(nativeCell!=null) {
            nativeCell.setUltraTelArchivePreview(null);
            removeView(nativeCell);
            nativeCell=null;
        }
    }

    private boolean bindNative(UltraTelMessageHistory.Entry entry,Runnable open,int bound) {
        final MessageObject original=UltraTelMessageHistory.presentation(account,entry);
        if(original==null || (original.type!=MessageObject.TYPE_TEXT &&
            original.type!=MessageObject.TYPE_PHOTO && original.type!=MessageObject.TYPE_VIDEO &&
            original.type!=MessageObject.TYPE_FILE))return false;
        try {
            ChatMessageCell renderer=new ChatMessageCell(getContext(),account,false,null,resourcesProvider);
            renderer.setUltraTelArchiveMode(open!=null && (entry.hasMedia() || entry.hasReference()));
            renderer.setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {
                @Override public boolean canPerformActions() { return false; }
                @Override public boolean canPerformReply() { return false; }
            });
            nativeCell=renderer;
            nativeOpen=open!=null && (entry.hasMedia() || entry.hasReference())?open:null;
            setPadding(0,0,0,0);
            bubble.setVisibility(View.GONE);
            addView(renderer,new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
            renderer.setMessageObject(original,null,false,false,false);
            if(entry.hasReference())entry.loadPreview(preview->{
                if(generation==bound && nativeCell==renderer && preview!=null)
                    renderer.setUltraTelArchivePreview(preview.thumbnail);
            });
            return true;
        } catch(Exception ignored) {
            clearNative();
            return false;
        }
    }

    // The RecyclerView sees a local wrapper, never a live ChatMessageCell.
    // Inline button labels and forwarding headers are drawn but cannot invoke
    // the original Telegram message's callbacks. Only the media area is active.
    private boolean insideNativeMedia(float x,float y) {
        if(nativeCell==null || nativeOpen==null || y>=nativeCell.getBackgroundHeight())return false;
        MessageObject object=nativeCell.getMessageObject();
        return object!=null && (object.type==MessageObject.TYPE_FILE ?
            x>=nativeCell.getBoundsLeft() && x<=nativeCell.getBoundsRight() :
            nativeCell.getPhotoImage().isInsideImage(x,y));
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        return nativeCell!=null || super.onInterceptTouchEvent(event);
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if(nativeCell==null)return super.onTouchEvent(event);
        archiveGesture.onTouchEvent(event);
        return true;
    }
    @Override public boolean performClick() {
        super.performClick();
        if(localMenu!=null){localMenu.run();return true;}
        return false;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if(nativeCell!=null) { super.onMeasure(widthSpec,heightSpec); return; }
        int max = Math.max(AndroidUtilities.dp(64), (int)(View.MeasureSpec.getSize(widthSpec)*.78f)-AndroidUtilities.dp(20));
        body.setMaxWidth(max);
        attachment.setMaxWidth(Math.max(AndroidUtilities.dp(60),max-AndroidUtilities.dp(54)));
        fileDetails.setMaxWidth(Math.max(AndroidUtilities.dp(60),max-AndroidUtilities.dp(54)));
        int w=Math.min(max,AndroidUtilities.dp(220));
        int h=UltraTelHistoryPresentation.previewHeight(dimensionsWidth,dimensionsHeight,w);
        if(previewWidth!=w || previewHeight!=h) {
            previewWidth=w;previewHeight=h;
            LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)artwork.getLayoutParams();
            lp.width=w;lp.height=h;
        }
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

    private static GradientDrawable rounded(int color,int radius) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(AndroidUtilities.dp(radius));
        return shape;
    }
    private void action(ImageView icon,int resource,int color,int background,String label) {
        icon.setImageResource(resource);
        icon.setColorFilter(color);
        icon.setBackground(rounded(background,24));
        icon.setContentDescription(label);
    }

    public void bind(UltraTelMessageHistory.Entry entry,int bg,int foreground,int deleted,Runnable open,Runnable menu) {
        final int bound=++generation;
        clearNative();
        localMenu=entry!=null?menu:null;
        setClickable(localMenu!=null);
        setFocusable(localMenu!=null);
        bubble.setOnClickListener(localMenu!=null?v->localMenu.run():null);
        bubble.setOnLongClickListener(localMenu!=null?v->{localMenu.run();return true;}:null);
        artwork.setOnLongClickListener(localMenu!=null?v->{localMenu.run();return true;}:null);
        documentRow.setOnLongClickListener(localMenu!=null?v->{localMenu.run();return true;}:null);
        dimensionsWidth=dimensionsHeight=0;
        thumbnail.setImageDrawable(null);
        duration.setText("");
        duration.setVisibility(View.GONE);
        artwork.setVisibility(View.GONE);
        artwork.setOnClickListener(null);
        artwork.setClickable(false);
        documentRow.setVisibility(View.GONE);
        documentRow.setOnClickListener(null);
        documentRow.setClickable(false);
        fileDetails.setText("");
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
        if(bindNative(entry,open,bound)) {
            setContentDescription(entry.text+" "+LocaleController.getString(R.string.UltraTelHistoryDeleted)+" "+
                LocaleController.getInstance().getFormatterDay().format(entry.sentAt*1000L));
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
        if (media) {
            int kind=UltraTelHistoryPresentation.kind(entry.mime);
            boolean visual=kind!=UltraTelHistoryPresentation.DOCUMENT;
            boolean canOpen=open!=null && (entry.hasMedia() || entry.hasReference());
            String actionLabel=LocaleController.getString(entry.hasMedia()?R.string.Open:R.string.AccActionDownload);
            artwork.setVisibility(visual?View.VISIBLE:View.GONE);
            documentRow.setVisibility(visual?View.GONE:View.VISIBLE);
            fileDetails.setTextColor(foreground);
            fileDetails.setAlpha(.75f);
            attachment.setText(entry.mediaName);
            fileDetails.setText(entry.hasMedia()?AndroidUtilities.formatFileSize(entry.mediaBytes):canOpen?actionLabel:"");
            fileDetails.setVisibility(entry.hasMedia() || canOpen?View.VISIBLE:View.GONE);
            if(visual) {
                artwork.setBackground(rounded((foreground&0x00ffffff)|0x20000000,10));
                duration.setBackground(rounded(0x99000000,5));
                action(artworkAction,kind==UltraTelHistoryPresentation.VIDEO && entry.hasMedia()?
                    android.R.drawable.ic_media_play:entry.hasMedia()?android.R.drawable.ic_menu_view:
                    android.R.drawable.stat_sys_download,Color.WHITE,0x99000000,actionLabel);
                artworkAction.setVisibility(canOpen?View.VISIBLE:View.GONE);
                artworkAction.setAlpha(canOpen?1f:.5f);
                artwork.setContentDescription(entry.mediaName+" · "+actionLabel);
                if(canOpen) {
                    artwork.setOnClickListener(v->open.run());
                    artwork.setClickable(true);
                }
            } else {
                action(fileAction,entry.hasMedia() || !canOpen?android.R.drawable.ic_menu_agenda:
                    android.R.drawable.stat_sys_download,foreground,(foreground&0x00ffffff)|0x20000000,actionLabel);
                fileAction.setAlpha(canOpen?1f:.5f);
                if(canOpen) {
                    documentRow.setOnClickListener(v->open.run());
                    documentRow.setClickable(true);
                }
            }
            if(entry.hasReference()) entry.loadPreview(preview->{
                // RecyclerView may have rebound this view while decoding.
                if(generation!=bound || preview==null)return;
                if(visual) {
                    dimensionsWidth=preview.width;dimensionsHeight=preview.height;
                    if(preview.thumbnail!=null) thumbnail.setImageBitmap(preview.thumbnail);
                    if(canOpen && preview.cached) action(artworkAction,kind==UltraTelHistoryPresentation.VIDEO?
                        android.R.drawable.ic_media_play:android.R.drawable.ic_menu_view,Color.WHITE,0x99000000,LocaleController.getString(R.string.Open));
                    String stampDuration=UltraTelHistoryPresentation.duration(preview.duration);
                    duration.setText(stampDuration);
                    duration.setVisibility(stampDuration.isEmpty()?View.GONE:View.VISIBLE);
                    artwork.requestLayout();
                } else if(preview.size>0) {
                    String size=AndroidUtilities.formatFileSize(preview.size);
                    fileDetails.setVisibility(View.VISIBLE);
                    String label=preview.cached?LocaleController.getString(R.string.Open):actionLabel;
                    fileDetails.setText(canOpen?size+" · "+label:size);
                    if(canOpen && preview.cached) action(fileAction,android.R.drawable.ic_menu_agenda,foreground,(foreground&0x00ffffff)|0x20000000,label);
                }
            });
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