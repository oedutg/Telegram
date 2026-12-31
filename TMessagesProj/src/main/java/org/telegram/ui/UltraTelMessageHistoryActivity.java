package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.widget.Toast;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.UltraTelMessageHistory;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** Account-local archive, independent of ordinary conversations. */
public final class UltraTelMessageHistoryActivity extends UniversalFragment implements NotificationCenter.NotificationCenterDelegate {
    private static final int DELETED=10, EDITED=11, CLEAR=12, MEDIA=13, ENTRY_BASE=100;
    private ArrayList<UltraTelMessageHistory.Entry> entries=new ArrayList<>();
    private boolean loaded, destroyed, paused=true;
    private String pendingName;
    private UltraTelMessageHistory.Entry pendingEntry;
    private final long owner;

    public UltraTelMessageHistoryActivity(int account) {
        setCurrentAccount(account);
        owner=UserConfig.getInstance(account).getClientUserId();
    }

    @Override protected boolean useSimpleActionBar() { return true; }
    @Override protected RecyclerListView getListViewForSimpleGlass() { return listView; }
    @Override public boolean isSupportEdgeToEdge() { return true; }
    @Override protected CharSequence getTitle() { return getString(R.string.UltraTelHistoryTitle); }

    @Override public boolean onFragmentCreate() {
        if(!super.onFragmentCreate())return false;
        getNotificationCenter().addObserver(this,NotificationCenter.fileLoaded);
        getNotificationCenter().addObserver(this,NotificationCenter.fileLoadFailed);
        return true;
    }
    @Override public View createView(Context context) {
        setHasOwnBackground(true);
        View view=super.createView(context);
        if (simpleActionBar != null) simpleActionBar.setBackButtonImage(parentLayout != null && parentLayout.isRightLayout()
            ? R.drawable.ic_ab_close : R.drawable.ic_ab_back);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        refresh();
        return view;
    }
    private void refresh() {
        UltraTelMessageHistory.load(currentAccount, rows -> {
            if (destroyed || owner!=UserConfig.getInstance(currentAccount).getClientUserId() || listView==null) return;
            entries=rows; loaded=true;
            listView.adapter.update(true);
        });
    }
    @Override public void onResume() { super.onResume(); paused=false; UltraTelMessageHistory.clearPreview(currentAccount); if (listView!=null) refresh(); }
    @Override public void onPause() { paused=true; super.onPause(); }
    @Override public void onFragmentDestroy() {
        destroyed=true; pendingEntry=null; pendingName=null;
        getNotificationCenter().removeObserver(this,NotificationCenter.fileLoaded);
        getNotificationCenter().removeObserver(this,NotificationCenter.fileLoadFailed);
        UltraTelMessageHistory.clearPreview(currentAccount); super.onFragmentDestroy();
    }
    private String kind(int k) { return getString(k==UltraTelMessageHistory.DELETED ? R.string.UltraTelHistoryDeleted : R.string.UltraTelHistoryEdited); }
    @Override protected void fillItems(ArrayList<UItem> items,UniversalAdapter adapter) {
        items.add(UItem.asHeader(getString(R.string.PrivateChats)));
        items.add(UItem.asCheck(DELETED,kind(UltraTelMessageHistory.DELETED)).setChecked(UltraTelMessageHistory.enabled(currentAccount,UltraTelMessageHistory.DELETED)));
        items.add(UItem.asCheck(EDITED,kind(UltraTelMessageHistory.EDITED)).setChecked(UltraTelMessageHistory.enabled(currentAccount,UltraTelMessageHistory.EDITED)));
        items.add(UItem.asCheck(MEDIA,getString(R.string.UltraTelHistoryMedia)).setChecked(UltraTelMessageHistory.enabled(currentAccount,UltraTelMessageHistory.MEDIA)));
        items.add(UItem.asShadow(getString(R.string.UltraTelHistoryInfo)));
        items.add(UItem.asButton(CLEAR,getString(R.string.ClearHistory)));
        items.add(UItem.asShadow(null));
        items.add(UItem.asHeader(getString(R.string.UltraTelHistoryTitle)));
        if (owner!=UserConfig.getInstance(currentAccount).getClientUserId()) return;
        if (entries.isEmpty()) {
            if (loaded) items.add(UItem.asShadow(getString(R.string.NoMessages)));
        } else {
            for(int i=0;i<entries.size();i++){
                UltraTelMessageHistory.Entry e=entries.get(i);
                items.add(UItem.asButton(ENTRY_BASE+i,e.chat,((e.hasMedia()||e.hasReference())?"📎 ":"")+kind(e.kind)));
            }
            items.add(UItem.asShadow(null));
        }
    }
    @Override protected void onClick(UItem item,View view,int position,float x,float y) {
        if (owner!=UserConfig.getInstance(currentAccount).getClientUserId()) return;
        if (item.id==DELETED || item.id==EDITED || item.id==MEDIA) {
            int k=item.id==DELETED?UltraTelMessageHistory.DELETED:item.id==EDITED?UltraTelMessageHistory.EDITED:UltraTelMessageHistory.MEDIA;
            UltraTelMessageHistory.setEnabled(currentAccount,k,!UltraTelMessageHistory.enabled(currentAccount,k));
            entries.removeIf(e -> e.kind==k && !UltraTelMessageHistory.enabled(currentAccount,k));
            if(k==UltraTelMessageHistory.MEDIA && !UltraTelMessageHistory.enabled(currentAccount,k)){
                for(UltraTelMessageHistory.Entry e:entries){e.assetId="";e.mediaBytes=0;e.mediaName="";e.mime="";}
                entries.removeIf(e -> e.text.isEmpty());
            }
            if(pendingEntry!=null && !UltraTelMessageHistory.enabled(currentAccount,k) && (k==UltraTelMessageHistory.MEDIA || pendingEntry.kind==k)){pendingName=null;pendingEntry=null;}
            listView.adapter.update(true); refresh(); return;
        }
        if (getParentActivity()==null)return;
        if (item.id==CLEAR) {
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(getString(R.string.ClearHistory))
                .setMessage(getString(R.string.UltraTelHistoryTitle))
                .setPositiveButton(getString(R.string.ClearHistory),(d,w)->{pendingEntry=null;pendingName=null;UltraTelMessageHistory.clear(currentAccount,this::refresh);})
                .setNegativeButton(getString(R.string.Cancel),null).create());
            return;
        }
        int pos=item.id-ENTRY_BASE;
        if (pos>=0 && pos<entries.size()) {
            UltraTelMessageHistory.Entry e=entries.get(pos);
            // Plain text; an already archived attachment opens only on explicit user action.
            String body=kind(e.kind)+"\n"+LocaleController.formatDateTime((int)(e.time/1000),true)+"\n\n"+e.text;
            if(!e.mediaName.isEmpty())body+="\n\n📎 "+e.mediaName;
            if(e.hasMedia())body+=" ("+AndroidUtilities.formatFileSize(e.mediaBytes)+")";
            AlertDialog.Builder details=new AlertDialog.Builder(getParentActivity()).setTitle(e.chat).setMessage(body);
            if(e.hasMedia()||e.hasReference()){
                String button=e.hasMedia()?getString(R.string.Open):getString(R.string.AccActionDownload)+" / "+getString(R.string.Open);
                details.setPositiveButton(button,(d,w)->open(e,true))
                    .setNegativeButton(getString(R.string.Cancel),null);
            }else details.setPositiveButton(getString(R.string.OK),null);
            showDialog(details.create());
        }
    }
    private void open(UltraTelMessageHistory.Entry entry,boolean allowDownload) {
        UltraTelMessageHistory.openMedia(currentAccount,entry,allowDownload,result->{
            if(destroyed || paused || owner!=UserConfig.getInstance(currentAccount).getClientUserId() ||
               !UltraTelMessageHistory.enabled(currentAccount,entry.kind) || !UltraTelMessageHistory.enabled(currentAccount,UltraTelMessageHistory.MEDIA) ||
               getParentActivity()==null){
                if(result.temporary && result.file!=null)result.file.delete();
                return;
            }
            if(result.pendingName!=null) {
                pendingName=result.pendingName;pendingEntry=entry;
                Toast.makeText(getParentActivity(),getString(R.string.Downloading),Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                if(result.file!=null && AndroidUtilities.openForView(result.file,result.file.getName(),entry.mime,getParentActivity(),null,true))return;
            }catch(Exception ignored){}
            if(result.temporary && result.file!=null)result.file.delete();
            showDialog(new AlertDialog.Builder(getParentActivity()).setMessage(getString(R.string.ErrorOccurred))
                .setPositiveButton(getString(R.string.OK),null).create());
        });
    }
    @Override public void didReceivedNotification(int id,int account,Object... args) {
        if(account!=currentAccount || pendingName==null || args.length==0 || !pendingName.equals(args[0]))return;
        UltraTelMessageHistory.Entry e=pendingEntry;
        pendingEntry=null;pendingName=null;
        if(destroyed||paused||getParentActivity()==null||e==null)return;
        if(id==NotificationCenter.fileLoaded)open(e,false);
        else if(id==NotificationCenter.fileLoadFailed)
            Toast.makeText(getParentActivity(),getString(R.string.ErrorOccurred),Toast.LENGTH_SHORT).show();
    }
    @Override protected boolean onLongClick(UItem item,View view,int position,float x,float y) { return false; }
}
