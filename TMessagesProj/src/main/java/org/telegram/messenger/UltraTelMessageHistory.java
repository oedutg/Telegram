package org.telegram.messenger;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;
import org.telegram.tgnet.SerializedData;

import androidx.core.util.Consumer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.TLGen_User;
import org.telegram.tlgen.TLGen_Dialog;
import org.telegram.tlgen.TLGen_UserFull;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Optional, on-device text history. Never modifies normal Telegram message deletion or sends anything. */
public final class UltraTelMessageHistory {
    public static final int DELETED = 1, EDITED = 2, MEDIA = 4;
    private static final int ALL = DELETED | EDITED | MEDIA, LIMIT = 500, MAX_FILE = 16 * 1024 * 1024;
    private static final long RETENTION = 30L * 24 * 60 * 60 * 1000;
    private static final String PREFIX = "ultratel_local_history_";
    private static final Object LOCK = new Object();
    private static final int SNAPSHOT_LIMIT = 12 * 1024;

    public static final class Entry {
        public final long dialogId, time;
        public final int messageId, kind, version;
        public int sentAt;
        public boolean outgoing;
        public final String chat, text;
        public String mediaName="", mime="", assetId="";
        private String mediaReference="";
        // Bounded original TL message, stored only inside the encrypted local archive.
        private String presentation="";
        public long mediaBytes;
        private UltraTelHistoryMedia.Candidate candidate;
        private int previewAccount=-1;
        private long previewOwner;
        /** Only entries returned by the verified history loader can produce a thumbnail. */
        public void loadPreview(Consumer<MediaPreview> done) {
            UltraTelMessageHistory.loadPreview(this,done);
        }
        public boolean hasMedia() { return !assetId.isEmpty() && mediaBytes>0; }
        public boolean hasReference() { return !mediaReference.isEmpty(); }
        Entry(long dialogId, int messageId, int kind, int version, long time, String chat, String text) {
            this.dialogId = dialogId; this.messageId = messageId; this.kind = kind; this.version=version;
            this.time = time; this.chat = chat; this.text = text;
        }
        Entry(JSONObject o) throws Exception {
            this(o.getLong("dialog"), o.getInt("message"), o.getInt("kind"),
                o.optInt("version"), o.getLong("time"), o.getString("chat"), o.getString("text"));
            sentAt=o.optInt("sentAt",0); outgoing=o.optBoolean("outgoing",false);
            mediaName=o.optString("mediaName",""); mime=o.optString("mime","");
            assetId=o.optString("assetId",""); mediaBytes=o.optLong("mediaBytes",0);
            mediaReference=o.optString("reference","");
            presentation=o.optString("presentation","");
        }
        JSONObject json() throws Exception {
            return new JSONObject().put("dialog",dialogId).put("message",messageId)
                .put("kind",kind).put("version",version).put("time",time).put("chat",chat).put("text",text)
                .put("sentAt",sentAt).put("outgoing",outgoing)
                .put("mediaName",mediaName).put("mime",mime).put("assetId",assetId).put("mediaBytes",mediaBytes).put("reference",mediaReference).put("presentation",presentation);
        }
    }
    private UltraTelMessageHistory() {}
    private static long owner(int account) { return UserConfig.getInstance(account).getClientUserId(); }
    private static SharedPreferences prefs(int account) { return MessagesController.getMainSettings(account); }
    static String keyName(int account, long user) { return PREFIX + account + "_" + user; }
    private static int mask(int account, long user) {
        return user == 0 || owner(account) != user ? 0 : prefs(account).getInt(PREFIX+user,0) & ALL;
    }
    public static boolean enabled(int account, int kind) { return (mask(account, owner(account)) & kind) != 0; }

    private static void historyChanged(int account,long user) {
        AndroidUtilities.runOnUIThread(() -> {
            if (owner(account)==user) NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.ultraTelHistoryChanged);
        });
    }
    public static void setEnabled(int account, int kind, boolean enabled) {
        long user = owner(account);
        if (user == 0 || (kind != DELETED && kind != EDITED && kind != MEDIA)) return;
        synchronized (LOCK) {
            int flags = mask(account,user);
            prefs(account).edit().putInt(PREFIX+user,enabled ? flags|kind : flags&~kind).apply();
        }
        if (!enabled) {
            MessagesStorage.getInstance(account).getStorageQueue().postRunnable(
                () -> { clearKind(account,user,kind); historyChanged(account,user); });
        } else historyChanged(account,user);
    }

    private static AtomicFile file(int account,long user) {
        return new AtomicFile(new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(),
            keyName(account,user)+".bin"));
    }
    private static KeyStore store() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null); return ks;
    }
    static SecretKey key(int account,long user,boolean create) throws Exception {
        String alias = keyName(account,user);
        KeyStore ks = store();
        SecretKey result = (SecretKey)ks.getKey(alias,null);
        if (result == null && create) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
            result = generator.generateKey();
        }
        return result;
    }
    private static ArrayList<Entry> read(int account,long user) throws Exception {
        ArrayList<Entry> entries = new ArrayList<>();
        AtomicFile target = file(account,user);
        byte[] raw;
        try (FileInputStream in = target.openRead(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size()+n > MAX_FILE) throw new IllegalStateException("archive too large");
                out.write(buffer,0,n);
            }
            raw = out.toByteArray();
        } catch (java.io.FileNotFoundException e) {
            if (!target.getBaseFile().exists()) return entries;
            throw e;
        }
        if (raw.length < 29 || raw[0] != 1) throw new IllegalStateException("bad archive");
        SecretKey secret = key(account,user,false);
        if (secret == null) throw new IllegalStateException("missing key");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,secret,new GCMParameterSpec(128,raw,1,12));
        JSONArray array = new JSONArray(new String(cipher.doFinal(raw,13,raw.length-13), StandardCharsets.UTF_8));
        for (int i = 0; i < array.length() && i < LIMIT; i++) entries.add(new Entry(array.getJSONObject(i)));
        return entries;
    }
    private static void prune(ArrayList<Entry> entries) {
        long cutoff = System.currentTimeMillis()-RETENTION;
        entries.removeIf(e -> e.time < cutoff || e.dialogId<=0 || DialogObject.isEncryptedDialog(e.dialogId));
        while (entries.size() > LIMIT) entries.remove(entries.size()-1);
    }
    private static void write(int account,long user,ArrayList<Entry> entries) throws Exception {
        AtomicFile target = file(account,user);
        prune(entries);
        if (entries.isEmpty()) { target.delete(); UltraTelHistoryMedia.prune(account,user,new HashSet<>()); return; }
        // Keep the existing archive size budget. Older snapshot metadata falls back to the previous renderer.
        int presentationBudget=2*1024*1024;
        for (Entry e:entries) {
            if(e.presentation.length()>presentationBudget)e.presentation="";
            else presentationBudget-=e.presentation.length();
        }
        JSONArray data = new JSONArray();
        for (Entry e:entries) data.put(e.json());
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(account,user,true));
        byte[] iv = cipher.getIV(), encrypted = cipher.doFinal(data.toString().getBytes(StandardCharsets.UTF_8));
        if (iv.length != 12 || encrypted.length+13 > MAX_FILE) throw new IllegalStateException("archive size");
        FileOutputStream out = target.startWrite();
        try {
            out.write(1); out.write(iv); out.write(encrypted);
            target.finishWrite(out);
        } catch (Exception e) {
            target.failWrite(out);
            throw e;
        }
        pruneAssets(account,user,entries);
    }
    private static void clearKind(int account,long user,int kind) {
        synchronized (LOCK) {
            try {
                if (mask(account,user)==0) { erase(account,user); return; }
                ArrayList<Entry> entries = read(account,user);
                if (kind==MEDIA) {
                    for (Entry e:entries) { if(!e.mediaName.isEmpty() || e.hasReference() || e.hasMedia()) e.presentation=""; e.assetId=""; e.mediaBytes=0; e.mediaName=""; e.mime=""; e.mediaReference=""; }
                    entries.removeIf(e -> e.text.isEmpty());
                    UltraTelHistoryMedia.clearPreview(account,user);
                } else entries.removeIf(e -> (e.kind & kind) != 0);
                write(account,user,entries);
            } catch (Exception e) {
                // No plaintext fallback or logging of archived content.
                erase(account,user);
            }
        }
    }
    private static void erase(int account,long user) {
        file(account,user).delete();
        UltraTelHistoryMedia.erase(account,user);
        try { store().deleteEntry(keyName(account,user)); } catch (Exception ignored) {}
    }
    public static void forgetOnLogout(int account) {
        long user = owner(account);
        if (user == 0) return;
        synchronized (LOCK) {
            prefs(account).edit().remove(PREFIX+user).apply();
            erase(account,user);
        }
    }
    public static void clear(int account,Runnable done) {
        long user = owner(account);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            synchronized (LOCK) { if (user != 0 && owner(account)==user) erase(account,user); }
            historyChanged(account,user);
            AndroidUtilities.runOnUIThread(done);
        });
    }
    /** Remove only one encrypted local archive entry; never call Telegram deletion APIs. */
    public static void removeLocalEntry(int account, Entry selected, Consumer<Boolean> done) {
        final long user=owner(account);
        if(selected==null || user==0 || selected.previewAccount!=account || selected.previewOwner!=user) {
            done.accept(false); return;
        }
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            boolean removed=false;
            synchronized(LOCK) {
                try {
                    if(owner(account)==user) {
                        ArrayList<Entry> entries=read(account,user);
                        removed=entries.removeIf(e->e.dialogId==selected.dialogId && e.messageId==selected.messageId &&
                            e.kind==selected.kind && e.time==selected.time && e.version==selected.version);
                        if(removed)write(account,user,entries);
                    }
                } catch(Exception ignored) { removed=false; }
            }
            final boolean ok=removed;
            if(ok)historyChanged(account,user);
            AndroidUtilities.runOnUIThread(()->done.accept(ok && owner(account)==user));
        });
    }
    public static boolean canShowDeletedInChat(int account,long dialogId) {
        return enabled(account,DELETED) && eligiblePeer(account,dialogId);
    }
    public static void loadDeletedForChat(int account,long dialogId,Consumer<ArrayList<Entry>> done) {
        if (!canShowDeletedInChat(account,dialogId)) { done.accept(new ArrayList<>()); return; }
        load(account,dialogId,done);
    }
    public static void load(int account, Consumer<ArrayList<Entry>> done) { load(account,0,done); }
    private static void load(int account,long onlyDialog,Consumer<ArrayList<Entry>> done) {
        long user=owner(account);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            ArrayList<Entry> result = new ArrayList<>();
            synchronized (LOCK) {
                try {
                    if (user != 0 && owner(account)==user) {
                        ArrayList<Entry> stored=read(account,user);
                        int old=stored.size(); prune(stored);
                        if (old!=stored.size()) write(account,user,stored);
                        pruneAssets(account,user,stored);
                        int flags=mask(account,user);
                        HashMap<Long, TLGen_User> checkedPeers = new HashMap<>();
                        for (Entry e:stored)
                            if ((onlyDialog==0 || (e.dialogId==onlyDialog && e.kind==DELETED)) &&
                                (flags&e.kind)!=0 && eligiblePeerOnStorage(account,e.dialogId,checkedPeers)!=null) {
                                if ((flags&MEDIA)==0) { if(!e.mediaName.isEmpty() || e.hasReference() || e.hasMedia()) e.presentation=""; e.assetId=""; e.mediaBytes=0; e.mediaName=""; e.mime=""; e.mediaReference=""; }
                                if(!e.text.isEmpty() || !e.mediaName.isEmpty()) {
                                    e.previewAccount=account; e.previewOwner=user;
                                    result.add(e);
                                }
                            }
                    }
                } catch (Exception ignored) {}
            }
            AndroidUtilities.runOnUIThread(() -> done.accept(owner(account)==user ? result : new ArrayList<>()));
        });
    }
    private static boolean privatePeer(int account,long dialogId) {
        return UltraTelHistoryPeerPolicy.isOrdinaryPeer(dialogId,owner(account),DialogObject.isEncryptedDialog(dialogId));
    }
    private static boolean protectedFull(TLGen_UserFull full) {
        return full!=null && (full.ttl_period!=0 || full.noforwards_peer_enabled || full.noforwards_my_enabled);
    }
    private static boolean eligiblePeer(int account,long dialogId) {
        if (!privatePeer(account,dialogId)) return false;
        MessagesController controller=MessagesController.getInstance(account);
        TLGen_Dialog dialog=controller.getDialog(dialogId);
        TLGen_User user=controller.getUser(dialogId);
        TLGen_UserFull full=controller.getUserFull(dialogId);
        // This is only a UI lookup gate. No entry can be returned until the storage
        // queue confirms persisted dialog and full info. Known protections deny immediately.
        return UltraTelHistoryPeerPolicy.mayRequestLookup(dialog!=null && dialog.ttl_period!=0,
            user!=null && user.support, protectedFull(full));
    }
    // On the storage queue, resolve persisted peer info when the memory cache is cold.
    // Missing full info or any known protection denies capture/viewing.
    private static TLGen_User eligiblePeerOnStorage(int account,long dialogId,HashMap<Long,TLGen_User> checked) {
        if (checked.containsKey(dialogId)) return checked.get(dialogId);
        TLGen_User result=null;
        if (privatePeer(account,dialogId)) {
            MessagesController controller=MessagesController.getInstance(account);
            MessagesStorage storage=MessagesStorage.getInstance(account);
            TLGen_Dialog dialog=controller.getDialog(dialogId);
            TLGen_User cachedUser=controller.getUser(dialogId);
            TLGen_UserFull cachedFull=controller.getUserFull(dialogId);
            boolean dialogFound=false, dialogProtected=dialog!=null && dialog.ttl_period!=0;
            SQLiteCursor cursor=null;
            try {
                cursor=storage.getDatabase().queryFinalized("SELECT ttl_period FROM dialogs WHERE did="+dialogId);
                if(cursor.next()) { dialogFound=true; dialogProtected |= cursor.intValue(0)!=0; }
            } catch(Exception ignored) {} finally { if(cursor!=null)cursor.dispose(); }
            if(dialogFound && !dialogProtected) {
                TLGen_User storedUser=storage.getUser(dialogId);
                HashSet<Long> ids=new HashSet<>(); ids.add(dialogId);
                ArrayList<TLGen_UserFull> fulls=storage.loadUserInfos(ids);
                TLGen_UserFull storedFull=fulls.isEmpty()?null:fulls.get(0);
                TLGen_User user=cachedUser!=null?cachedUser:storedUser;
                boolean support=(cachedUser!=null && cachedUser.support) || (storedUser!=null && storedUser.support);
                if(UltraTelHistoryPeerPolicy.allows(dialogFound,dialogProtected,user!=null,support,
                    cachedFull!=null,protectedFull(cachedFull),storedFull!=null,protectedFull(storedFull))) result=user;
            }
        }
        checked.put(dialogId,result);
        return result;
    }
    private static boolean ordinaryContent(TLRPC.Message m) {
        if (!(m instanceof TLRPC.TL_message) || m.id<=0 || m.ttl!=0 || m.ttl_period!=0 ||
             m.noforwards || MessageObject.isEphemeral(m) || m.action!=null ||
             (m.message!=null && m.message.length()>4096)) return false;
        if (m.media==null || m.media instanceof TLRPC.TL_messageMediaEmpty)
            return m.message!=null && !m.message.trim().isEmpty();
        if (m.media.ttl_seconds!=0 || MessageObject.isSecretMedia(m)) return false;
        return (m.media instanceof TLRPC.TL_messageMediaDocument && m.media.document!=null && m.media.document.key==null) ||
               (m.media instanceof TLRPC.TL_messageMediaPhoto && m.media.photo!=null);
    }
    // Never insert this copy into messages, messagesDict or Telegram storage. This is
    // a bounded presentation only; old archive entries retain the existing fallback.
    private static String snapshot(TLRPC.Message m) {
        SerializedData data = null;
        try {
            if (!ordinaryContent(m) || m.getObjectSize() > SNAPSHOT_LIMIT) return "";
            if ((m.media!=null && m.media.spoiler) || (m.restriction_reason!=null && !m.restriction_reason.isEmpty())) return "";
            data = new SerializedData();
            m.serializeToStream(data);
            byte[] bytes = data.toByteArray();
            return bytes.length > 0 && bytes.length <= SNAPSHOT_LIMIT ?
                Base64.encodeToString(bytes, Base64.NO_WRAP) : "";
        } catch (Exception ignored) { return ""; }
        finally { if (data != null) data.cleanup(); }
    }

    public static MessageObject presentation(int account, Entry e) {
        if (e == null || e.previewAccount != account || e.previewOwner != owner(account) ||
            e.kind != DELETED || !canShowDeletedInChat(account, e.dialogId) ||
            e.presentation.isEmpty() || e.presentation.length() > SNAPSHOT_LIMIT * 2) return null;
        SerializedData data = null;
        try {
            byte[] bytes = Base64.decode(e.presentation, Base64.NO_WRAP);
            if (bytes.length == 0 || bytes.length > SNAPSHOT_LIMIT) return null;
            data = new SerializedData(bytes);
            TLRPC.Message original = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
            if (original == null || !ordinaryContent(original) || (original.media!=null && original.media.spoiler) ||
                (original.restriction_reason!=null && !original.restriction_reason.isEmpty()) || original.id != e.messageId ||
                original.date != e.sentAt || MessageObject.getDialogId(original) != e.dialogId) return null;
            if (original.media != null && !(original.media instanceof TLRPC.TL_messageMediaEmpty) &&
                !enabled(account, MEDIA)) return null;
            // No live reply lookup, draft, local path or download metadata.
            original.attachPath = "";
            original.replyMessage = null;
            original.unread = false;
            original.media_unread = false;
            MessageObject copy = new MessageObject(account, original, false, false);
            copy.loadingCancelled = true;
            return copy;
        } catch (Exception ignored) { return null; }
        finally { if (data != null) data.cleanup(); }
    }

    // On the existing MessagesStorage queue, read only a prior ordinary text row,
    // before the normal server update removes or replaces it.
    private static ArrayList<Entry> prior(int account,long did,ArrayList<Integer> ids,int kind,TLRPC.Message replacement) {
        ArrayList<Entry> entries=new ArrayList<>();
        if (did<0 || ids==null || ids.isEmpty()) return entries;
        StringBuilder mids=new StringBuilder(); HashSet<Integer> included=new HashSet<>();
        for (Integer id:ids) {
            if (id==null || id<=0 || !included.add(id)) continue;
            if (mids.length()!=0)mids.append(',');
            mids.append(id);
            if (included.size()>=LIMIT) break;
        }
        if (mids.length()==0)return entries;
        SQLiteCursor c=null;
        try {
            c=MessagesStorage.getInstance(account).getDatabase().queryFinalized(
                "SELECT m.uid,m.mid,m.data FROM messages_v2 m JOIN dialogs d ON d.did=m.uid " +
                "WHERE m.uid>0 AND m.ttl=0 AND d.ttl_period=0 AND m.mid IN ("+mids+") AND "+
                "m.is_channel=0"+(did==0?"":" AND m.uid="+did));
            HashMap<Long, TLGen_User> checkedPeers=new HashMap<>();
            while (c.next()) {
                long dialog=c.longValue(0); int mid=c.intValue(1);
                TLGen_User peer=eligiblePeerOnStorage(account,dialog,checkedPeers);
                if (peer==null)continue;
                NativeByteBuffer buffer=c.byteBufferValue(2);
                if (buffer==null)continue;
                TLRPC.Message old;
                try { old=TLRPC.Message.TLdeserialize(buffer,buffer.readInt32(false),false); }
                finally { buffer.reuse(); }
                if (!ordinaryContent(old) || (replacement!=null &&
                    (!ordinaryContent(replacement) || (java.util.Objects.equals(old.message,replacement.message) &&
                     UltraTelHistoryMedia.identity(old).equals(UltraTelHistoryMedia.identity(replacement))))))continue;
                String chatName=UserObject.getUserName(peer);
                if (chatName==null || chatName.trim().isEmpty())continue;
                Entry entry=new Entry(dialog,mid,kind,old.edit_date!=0 ? old.edit_date : old.date,System.currentTimeMillis(),chatName,old.message==null?"":old.message);
                entry.sentAt=old.date; entry.outgoing=old.out;
                
                UltraTelHistoryMedia.Candidate candidate=enabled(account,MEDIA)?UltraTelHistoryMedia.candidate(account,old):null;
                if(candidate!=null){
                    entry.mediaName=candidate.name.length()>200?candidate.name.substring(0,200):candidate.name;
                    entry.mime=candidate.mime;
                    entry.candidate=candidate;
                }
                // Preserve the original reference even when a complete cached file is unavailable.
                if(enabled(account,MEDIA)) {
                    entry.mediaReference=UltraTelHistoryMedia.reference(old);
                    if(candidate==null && !entry.mediaReference.isEmpty()) {
                        if(old.media instanceof TLRPC.TL_messageMediaDocument) {
                            entry.mediaName=FileLoader.getAttachFileName(old.media.document);
                            String mime=old.media.document.mime_type;
                            entry.mime=mime!=null && mime.matches("[a-zA-Z0-9.+_-]{1,64}/[a-zA-Z0-9.+_-]{1,96}")?mime:"application/octet-stream";
                            if(entry.mediaName==null || entry.mediaName.isEmpty())entry.mediaName="document";
                        } else {
                            entry.mediaName="photo.jpg"; entry.mime="image/jpeg";
                        }
                        if(entry.mediaName.length()>200)entry.mediaName=entry.mediaName.substring(0,200);
                    }
                }
                if(entry.text.isEmpty() && entry.mediaName.isEmpty())continue;
                if (kind==DELETED && (old.media==null || old.media instanceof TLRPC.TL_messageMediaEmpty || (enabled(account,MEDIA) && !entry.mediaName.isEmpty())))
                    entry.presentation=snapshot(old);
                entries.add(entry);
            }
        } catch (Exception ignored) {} finally { if(c!=null)c.dispose(); }
        return entries;
    }
    private static void append(int account,long user,int kind,ArrayList<Entry> added) {
        if (added.isEmpty())return;
        synchronized (LOCK) {
            if ((mask(account,user)&kind)==0)return;
            try {
                ArrayList<Entry> items=read(account,user);
                prune(items);
                pruneAssets(account,user,items);
                long copied=0;
                for (Entry e:added) {
                    // Deduplicate retransmitted events without merging distinct messages or later versions.
                    if (kind==DELETED && items.stream().anyMatch(x -> x.kind==kind && x.dialogId==e.dialogId && x.messageId==e.messageId)) continue;
                    else if (items.stream().anyMatch(x -> x.kind==kind && x.dialogId==e.dialogId && x.messageId==e.messageId && x.version==e.version && x.text.equals(e.text) && x.mediaName.equals(e.mediaName))) continue;
                    if((mask(account,user)&MEDIA)!=0 && e.candidate!=null && e.candidate.source!=null &&
                        e.candidate.bytes>0 && copied+e.candidate.bytes<=UltraTelHistoryMedia.TOTAL_LIMIT) {
                        makeSpace(account,user,items,e.candidate.bytes);
                        String id=UltraTelHistoryMedia.capture(account,user,e.candidate);
                        if(id!=null){e.assetId=id;e.mediaBytes=e.candidate.bytes;copied+=e.mediaBytes;}
                    }
                    e.candidate=null;
                    items.add(0,e);
                    prune(items);
                }
                write(account,user,items);
                if (kind==DELETED) historyChanged(account,user);
            } catch (Exception ignored) {}
        }
    }
    private static void pruneAssets(int account,long user,ArrayList<Entry> entries){
        HashSet<String> retained=new HashSet<>();
        for(Entry e:entries)if(e.hasMedia())retained.add(e.assetId);
        UltraTelHistoryMedia.prune(account,user,retained);
    }
    private static void makeSpace(int account,long user,ArrayList<Entry> entries,long incoming) {
        long used=0;
        for(Entry e:entries)if(e.hasMedia())used+=e.mediaBytes;
        for(int i=entries.size()-1;i>=0 && used+incoming>UltraTelHistoryMedia.TOTAL_LIMIT;i--){
            Entry e=entries.get(i); if(!e.hasMedia())continue;
            used-=e.mediaBytes;
            UltraTelHistoryMedia.remove(account,user,e.assetId);
            e.assetId=""; e.mediaBytes=0;
        }
        pruneAssets(account,user,entries);
    }
    public static void clearPreview(int account){
        long user=owner(account);
        if(user!=0)MessagesStorage.getInstance(account).getStorageQueue().postRunnable(
            () -> UltraTelHistoryMedia.clearPreview(account,user));
    }
    public static final class MediaPreview {
        public final Bitmap thumbnail;
        public final int width,height,duration;
        public final long size;
        public final boolean cached;
        MediaPreview(Bitmap thumbnail,int width,int height,int duration,long size,boolean cached) {
            this.thumbnail=thumbnail;this.width=width;this.height=height;this.duration=duration;this.size=size;this.cached=cached;
        }
    }
    private static void loadPreview(Entry e,Consumer<MediaPreview> done) {
        final int account=e.previewAccount;
        final long user=e.previewOwner;
        if(account<0 || user==0 || owner(account)!=user || e.kind!=DELETED ||
           !enabled(account,MEDIA) || !canShowDeletedInChat(account,e.dialogId)) { done.accept(null); return; }
        // No download or decryption of full archived media during rendering.
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            boolean allowed=false;
            try {
                allowed=owner(account)==user && (mask(account,user)&(DELETED|MEDIA))==(DELETED|MEDIA) &&
                    eligiblePeerOnStorage(account,e.dialogId,new HashMap<>())!=null;
            } catch(Exception ignored) {}
            if(!allowed) { AndroidUtilities.runOnUIThread(()->done.accept(null)); return; }
            Utilities.globalQueue.postRunnable(()->{
                MediaPreview preview=null;
                if(owner(account)==user && (mask(account,user)&(DELETED|MEDIA))==(DELETED|MEDIA))
                    preview=UltraTelHistoryMedia.preview(account,e.mediaReference);
                final MediaPreview result=preview;
                AndroidUtilities.runOnUIThread(() -> done.accept(owner(account)==user &&
                    enabled(account,MEDIA) && canShowDeletedInChat(account,e.dialogId)?result:null));
            });
        });
    }

    /** A native playback offer for an ordinary video whose original reference was received earlier. */
    public static final class StreamOffer {
        public final Uri uri;
        public final String cachePath;
        public final int width,height,duration;
        public final long size;
        StreamOffer(Uri uri,String cachePath,int width,int height,int duration,long size) {
            this.uri=uri;this.cachePath=cachePath;this.width=width;this.height=height;this.duration=duration;this.size=size;
        }
    }
    public static final class OpenResult {
        public final File file;
        public final boolean temporary;
        public final String pendingName;
        public final StreamOffer stream;
        OpenResult(File file,boolean temporary,String pendingName) {
            this(file,temporary,pendingName,null);
        }
        OpenResult(File file,boolean temporary,String pendingName,StreamOffer stream) {
            this.file=file;this.temporary=temporary;this.pendingName=pendingName;this.stream=stream;
        }
    }
    public static void openMedia(int account,Entry selected,boolean allowDownload,Consumer<OpenResult> done) {
        openMedia(account,selected,allowDownload,null,null,done);
    }
    public static void openMedia(int account,Entry selected,boolean allowDownload,File completed,String completedName,Consumer<OpenResult> done) {
        openMedia(account,selected,allowDownload,completed,completedName,false,done);
    }
    public static void openMedia(int account,Entry selected,boolean allowDownload,File completed,String completedName,boolean preferStream,Consumer<OpenResult> done) {
        long user=owner(account);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            OpenResult opened=new OpenResult(null,false,null);
            synchronized(LOCK){
                try {
                    if(user!=0 && owner(account)==user && (mask(account,user)&MEDIA)!=0){
                        ArrayList<Entry> entries=read(account,user);prune(entries);
                        HashMap<Long, TLGen_User> checkedPeers=new HashMap<>();
                        for(Entry e:entries){
                            if(e.dialogId==selected.dialogId && e.messageId==selected.messageId && e.kind==selected.kind &&
                               e.time==selected.time && e.version==selected.version && (mask(account,user)&e.kind)!=0 &&
                               eligiblePeerOnStorage(account,e.dialogId,checkedPeers)!=null){
                                File file=e.hasMedia()?UltraTelHistoryMedia.open(account,user,e.assetId,e.mediaName,e.mime,e.mediaBytes):null;
                                if(file!=null)opened=new OpenResult(file,true,null);
                                else if(e.hasReference()){
                                    UltraTelHistoryMedia.RefResult result=UltraTelHistoryMedia.openReference(account,e.mediaReference,false,completed,completedName);
                                    if(result.file==null && allowDownload && preferStream && e.kind==DELETED) {
                                        StreamOffer offer=UltraTelHistoryMedia.streamFor(account,user,e.mediaReference);
                                        if(offer!=null) {
                                            opened=new OpenResult(null,false,null,offer);
                                            break;
                                        }
                                    }
                                    if(result.file==null && allowDownload)
                                        result=UltraTelHistoryMedia.openReference(account,e.mediaReference,allowDownload,completed,completedName);
                                    opened=new OpenResult(result.file,false,result.pendingName);
                                    // Keep small successfully downloaded ordinary files in the encrypted archive too.
                                    if(result.file!=null && result.file.length()>0 && result.file.length()<=UltraTelHistoryMedia.FILE_LIMIT){
                                        long bytes=result.file.length();
                                        makeSpace(account,user,entries,bytes);
                                        String asset=UltraTelHistoryMedia.capture(account,user,
                                            new UltraTelHistoryMedia.Candidate(e.mediaName,e.mime,"",result.file,bytes));
                                        if(asset!=null){
                                            e.assetId=asset;e.mediaBytes=bytes;write(account,user,entries);
                                            // The validated native cache file is already readable; do not
                                            // decrypt a second copy just to start playback.
                                        }
                                    }
                                }
                                break;
                            }
                        }
                    }
                }catch(Exception ignored){}
            }
            final OpenResult output=opened;
            AndroidUtilities.runOnUIThread(() -> {
                if(owner(account)!=user){
                    if(output.temporary && output.file!=null)output.file.delete();
                    done.accept(new OpenResult(null,false,null));
                }else done.accept(output);
            });
        });
    }
    public static void beforeServerDelete(int account,long user,long dialogId,ArrayList<Integer> ids) {
        if (dialogId>=0 && (mask(account,user)&DELETED)!=0)append(account,user,DELETED,prior(account,dialogId,ids,DELETED,null));
    }
    public static void beforeServerEdit(int account,long dialogId,List<TLRPC.Message> replacements) {
        long user=owner(account);
        if (dialogId<=0 || (mask(account,user)&EDITED)==0)return;
        // Enqueue immediately before the existing persistence call, preserving FIFO ordering.
        final ArrayList<TLRPC.Message> copy=new ArrayList<>(replacements);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            if ((mask(account,user)&EDITED)==0)return;
            ArrayList<Entry> entries=new ArrayList<>();
            for (TLRPC.Message m:copy) {
                if (!ordinaryContent(m))continue;
                ArrayList<Integer> ids=new ArrayList<>();ids.add(m.id);
                entries.addAll(prior(account,dialogId,ids,EDITED,m));
            }
            append(account,user,EDITED,entries);
        });
    }
}
