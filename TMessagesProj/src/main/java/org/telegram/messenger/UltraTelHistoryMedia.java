package org.telegram.messenger;

import android.util.AtomicFile;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.net.Uri;
import java.util.List;
import android.util.Base64;
import android.webkit.MimeTypeMap;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.SerializedData;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

/** Copies only complete, already downloaded ordinary attachments from Telegram cache directories. */
final class UltraTelHistoryMedia {
    static final long FILE_LIMIT=50L*1024*1024, TOTAL_LIMIT=250L*1024*1024;
    private static final int REFERENCE_LIMIT=16*1024;
    static final class Candidate {
        final String name,mime,identity;
        final File source;
        final long bytes;
        Candidate(String name,String mime,String identity,File source,long bytes) {
            this.name=name;this.mime=mime;this.identity=identity;this.source=source;this.bytes=bytes;
        }
    }
    private UltraTelHistoryMedia() {}
    static String identity(TLRPC.Message m) {
        if (m.media instanceof TLRPC.TL_messageMediaPhoto && m.media.photo!=null)
            return "p:"+m.media.photo.id;
        if (m.media instanceof TLRPC.TL_messageMediaDocument && m.media.document!=null)
            return "d:"+m.media.document.id;
        return "";
    }
    private static boolean inside(File file,File root) throws Exception {
        if (root==null)return false;
        String r=root.getCanonicalPath(), f=file.getCanonicalPath();
        return r.length()>1 && f.startsWith(r+File.separator);
    }
    private static File fullFile(File source,long expected) { return completeFile(source,expected,FILE_LIMIT); }
    private static File completeFile(File source,long expected,long maxBytes) {
        try {
            if(source==null || expected<=0 || expected>maxBytes || !source.isFile() ||
                !source.canRead() || source.length()!=expected)return null;
            for(int kind:new int[]{FileLoader.MEDIA_DIR_CACHE,FileLoader.MEDIA_DIR_IMAGE,
                FileLoader.MEDIA_DIR_VIDEO,FileLoader.MEDIA_DIR_AUDIO,FileLoader.MEDIA_DIR_DOCUMENT}) {
                if(inside(source,FileLoader.getDirectory(kind)))return source.getCanonicalFile();
            }
        }catch(Exception ignored){}
        return null;
    }
    private static File locate(int account,TLObject attach,long id,int dc,int type,long size) {
        return locate(account,attach,id,dc,type,size,FILE_LIMIT);
    }
    private static File locate(int account,TLObject attach,long id,int dc,int type,long size,long maxBytes) {
        if(size<=0 || size>maxBytes)return null;
        // The native getPathToMessage() can use the selected account's file database.
        // Here lookup is explicitly constrained to the account that owns the update.
        try {
            String mapped=FileLoader.getInstance(account).getFileDatabase().getPath(id,dc,type,true);
            File found=completeFile(mapped!=null?new File(mapped):null,size,maxBytes);
            if(found!=null)return found;
            String leaf=FileLoader.getAttachFileName(attach);
            if(leaf==null || leaf.isEmpty() || !new File(leaf).getName().equals(leaf))return null;
            found=completeFile(new File(FileLoader.getDirectory(type),leaf),size,maxBytes);
            if(found!=null)return found;
            return completeFile(new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE),leaf),size,maxBytes);
        }catch(Exception ignored){return null;}
    }
    static Candidate candidate(int account,TLRPC.Message m) {
        if (m.media==null || m.media.ttl_seconds!=0)return null;
        String identity=identity(m);
        if(identity.isEmpty())return null;
        if(m.media instanceof TLRPC.TL_messageMediaDocument) {
            TLRPC.Document doc=m.media.document;
            if(doc==null || doc.key!=null || doc.id==0)return null;
            String mime=doc.mime_type==null||!doc.mime_type.matches("[a-zA-Z0-9.+_-]{1,64}/[a-zA-Z0-9.+_-]{1,96}")?"application/octet-stream":doc.mime_type;
            String name=FileLoader.getDocumentFileName(doc);
            if(name==null || name.isEmpty()) name=FileLoader.getAttachFileName(doc);
            if(name==null || name.isEmpty())return null;
            int type=MessageObject.isVoiceDocument(doc)?FileLoader.MEDIA_DIR_AUDIO:
                MessageObject.isVideoDocument(doc)?FileLoader.MEDIA_DIR_VIDEO:FileLoader.MEDIA_DIR_DOCUMENT;
            return new Candidate(name,mime,identity,locate(account,doc,doc.id,doc.dc_id,type,doc.size),doc.size);
        }
        if(m.media instanceof TLRPC.TL_messageMediaPhoto && m.media.photo!=null) {
            TLRPC.PhotoSize size=FileLoader.getClosestPhotoSizeWithSize(m.media.photo.sizes,
                AndroidUtilities.getPhotoSize(true),false,null,true);
            if(size==null || size.location==null || size.location.key!=null || size.size<=0)return null;
            String name=FileLoader.getAttachFileName(size);
            if(name==null || name.isEmpty())return null;
            int type=FileLoader.MEDIA_DIR_IMAGE;
            return new Candidate(name,"image/jpeg",identity,locate(account,size,size.location.volume_id,
                size.location.dc_id+(size.location.local_id<<16),type,size.size),size.size);
        }
        return null;
    }
    /** Keep only the original ordinary media TL reference, not the containing message.
     * It is encrypted in the history metadata and cannot be refreshed from a deleted message.
     */
    static String reference(TLRPC.Message m) {
        if(m.media==null || m.media.ttl_seconds!=0 || identity(m).isEmpty())return "";
        if(m.media instanceof TLRPC.TL_messageMediaDocument &&
           (m.media.document==null || m.media.document.key!=null || m.media.document.file_reference==null || m.media.document.file_reference.length==0))return "";
        if(m.media instanceof TLRPC.TL_messageMediaPhoto &&
           (m.media.photo==null || m.media.photo.file_reference==null || m.media.photo.file_reference.length==0))return "";
        if(m.media.getObjectSize()>REFERENCE_LIMIT)return "";
        SerializedData data=new SerializedData();
        try{
            m.media.serializeToStream(data);
            byte[] bytes=data.toByteArray();
            return bytes.length>0 && bytes.length<=REFERENCE_LIMIT?Base64.encodeToString(bytes,Base64.NO_WRAP):"";
        }catch(Exception ignored){return "";}finally{data.cleanup();}
    }
    static final class RefResult {
        final File file;
        final String pendingName;
        RefResult(File file,String pendingName){this.file=file;this.pendingName=pendingName;}
    }
    /** User-initiated native cache download. Null parent means a stale reference fails normally. */
    static RefResult openReference(int account,String encoded,boolean allowDownload) {
        return openReference(account,encoded,allowDownload,null,null);
    }
    /** The native completion callback carries the actual cache file. Accept it only
     * for the same original reference, with the exact expected name, byte count and cache root. */
    private static File completedFile(File file,String eventName,String expectedName,long expectedSize) {
        if(file==null || eventName==null || expectedName==null || !eventName.equals(expectedName) ||
           !expectedName.equals(file.getName()))return null;
        return completeFile(file,expectedSize,Long.MAX_VALUE);
    }
    static RefResult openReference(int account,String encoded,boolean allowDownload,File completed,String completedName) {
        if(encoded==null || encoded.isEmpty() || encoded.length()>REFERENCE_LIMIT*2)return new RefResult(null,null);
        SerializedData sd=null;
        try {
            byte[] bytes=Base64.decode(encoded,Base64.NO_WRAP);
            if(bytes.length==0 || bytes.length>REFERENCE_LIMIT)return new RefResult(null,null);
            sd=new SerializedData(bytes);
            TLRPC.MessageMedia media=TLRPC.MessageMedia.TLdeserialize(sd,sd.readInt32(false),false);
            if(media==null || media.ttl_seconds!=0)return new RefResult(null,null);
            FileLoader loader=FileLoader.getInstance(account);
            if(media instanceof TLRPC.TL_messageMediaDocument && media.document!=null){
                TLRPC.Document doc=media.document;
                if(doc.key!=null || doc.file_reference==null || doc.file_reference.length==0 || doc.size<=0 || !safeMime(doc.mime_type))return new RefResult(null,null);
                int type=MessageObject.isVoiceDocument(doc)?FileLoader.MEDIA_DIR_AUDIO:
                    MessageObject.isVideoDocument(doc)?FileLoader.MEDIA_DIR_VIDEO:FileLoader.MEDIA_DIR_DOCUMENT;
                String filename=FileLoader.getAttachFileName(doc);
                File cached=completedFile(completed,completedName,filename,doc.size);
                if(cached==null)cached=locate(account,doc,doc.id,doc.dc_id,type,doc.size,Long.MAX_VALUE);
                if(cached!=null)return new RefResult(cached,null);
                if(!allowDownload)return new RefResult(null,null);
                if(filename==null || filename.isEmpty())return new RefResult(null,null);
                // No missing-message lookup, access-hash substitution or forced reference refresh.
                if(!loader.isLoadingFile(filename))loader.loadFile(doc,null,FileLoader.PRIORITY_NORMAL,1);
                return new RefResult(null,filename);
            }
            if(media instanceof TLRPC.TL_messageMediaPhoto && media.photo!=null){
                TLRPC.Photo photo=media.photo;
                if(photo.file_reference==null || photo.file_reference.length==0)return new RefResult(null,null);
                TLRPC.PhotoSize size=FileLoader.getClosestPhotoSizeWithSize(photo.sizes,AndroidUtilities.getPhotoSize(true),false,null,true);
                if(size==null || size.location==null || size.location.key!=null || size.size<=0)return new RefResult(null,null);
                String filename=FileLoader.getAttachFileName(size);
                File cached=completedFile(completed,completedName,filename,size.size);
                if(cached==null)cached=locate(account,size,size.location.volume_id,size.location.dc_id+(size.location.local_id<<16),
                    FileLoader.MEDIA_DIR_IMAGE,size.size,Long.MAX_VALUE);
                if(cached!=null)return new RefResult(cached,null);
                if(!allowDownload)return new RefResult(null,null);
                ImageLocation image=ImageLocation.getForPhoto(size,photo);
                if(filename==null || filename.isEmpty() || image==null)return new RefResult(null,null);
                if(!loader.isLoadingFile(filename))loader.loadFile(image,null,"jpg",FileLoader.PRIORITY_NORMAL,1);
                return new RefResult(null,filename);
            }
        }catch(Exception ignored){}finally{if(sd!=null)sd.cleanup();}
        return new RefResult(null,null);
    }

    /** Only used after an explicit in-chat tap. No parent message or reference refresh. */
    static UltraTelMessageHistory.StreamOffer streamFor(int account,long user,String encoded) {
        if(!SharedConfig.streamMedia || user==0 || UserConfig.getInstance(account).getClientUserId()!=user ||
            encoded==null || encoded.isEmpty() || encoded.length()>REFERENCE_LIMIT*2)return null;
        SerializedData sd=null;
        try {
            byte[] bytes=Base64.decode(encoded,Base64.NO_WRAP);
            if(bytes.length==0 || bytes.length>REFERENCE_LIMIT)return null;
            sd=new SerializedData(bytes);
            TLRPC.MessageMedia media=TLRPC.MessageMedia.TLdeserialize(sd,sd.readInt32(false),false);
            if(!(media instanceof TLRPC.TL_messageMediaDocument) || media.ttl_seconds!=0 || media.spoiler)return null;
            TLRPC.Document doc=media.document;
            if(doc==null || doc.key!=null || doc.id==0 || doc.access_hash==0 || doc.dc_id<=0 ||
               doc.size<=0 || doc.file_reference==null || doc.file_reference.length==0 ||
               !safeMime(doc.mime_type) || !doc.mime_type.startsWith("video/") || !MessageObject.isVideoDocument(doc))return null;
            Boolean supportsStreaming=null;
            int width=0,height=0,duration=0;
            for(TLRPC.DocumentAttribute attr:doc.attributes) {
                if(attr instanceof TLRPC.TL_documentAttributeVideo) {
                    supportsStreaming=attr.supports_streaming;
                    width=attr.w;height=attr.h;
                    duration=(int)Math.max(0,Math.min(86400,Math.round(attr.duration)));
                    break;
                }
            }
            if(!UltraTelHistoryStreamPolicy.canStream(SharedConfig.streamMedia,SharedConfig.streamAllVideo,supportsStreaming,SharedConfig.streamMkv,doc.mime_type))return null;
            String name=FileLoader.getAttachFileName(doc);
            if(name==null || name.isEmpty() || !new File(name).getName().equals(name))return null;
            // This ordinary path identifies the item for the local-only viewer. The streaming
            // URI is passed separately, never used as a path or written to storage.
            File directory=FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
            if(directory==null)return null;
            Uri uri=FileStreamLoadOperation.prepareArchiveUri(account,user,doc);
            if(uri==null)return null;
            return new UltraTelMessageHistory.StreamOffer(uri,new File(directory,name).getAbsolutePath(),
                Math.max(0,width),Math.max(0,height),duration,doc.size);
        }catch(Exception ignored){return null;}finally{if(sd!=null)sd.cleanup();}
    }

    /** Recreate a bounded preview from the original received metadata or the ordinary local image cache.
     * This method never starts a transfer and never refreshes an expired reference.
     */
    static UltraTelMessageHistory.MediaPreview preview(int account,String encoded) {
        if(encoded==null || encoded.isEmpty() || encoded.length()>REFERENCE_LIMIT*2)return null;
        SerializedData sd=null;
        try {
            byte[] bytes=Base64.decode(encoded,Base64.NO_WRAP);
            if(bytes.length==0 || bytes.length>REFERENCE_LIMIT)return null;
            sd=new SerializedData(bytes);
            TLRPC.MessageMedia media=TLRPC.MessageMedia.TLdeserialize(sd,sd.readInt32(false),false);
            if(media==null || media.ttl_seconds!=0)return null;
            List<TLRPC.PhotoSize> thumbs=null;
            boolean video=false,photo=false;
            int width=0,height=0,duration=0;
            long size=0;
            if(media instanceof TLRPC.TL_messageMediaDocument && media.document!=null) {
                TLRPC.Document doc=media.document;
                if(doc.key!=null || !safeMime(doc.mime_type))return null;
                size=doc.size;
                video=MessageObject.isVideoDocument(doc);
                if(video) {
                    thumbs=doc.thumbs;
                    for(TLRPC.DocumentAttribute attr:doc.attributes)
                        if(attr instanceof TLRPC.TL_documentAttributeVideo) {
                            width=attr.w; height=attr.h;
                            duration=(int)Math.max(0,Math.min(86400,Math.round(attr.duration)));
                            break;
                        }
                }
            } else if(media instanceof TLRPC.TL_messageMediaPhoto && media.photo!=null) {
                photo=true;
                thumbs=media.photo.sizes;
                for(TLRPC.PhotoSize s:thumbs)
                    if(s.w>0 && s.h>0 && (long)s.w*s.h>(long)width*height) {
                        width=s.w;height=s.h;size=s.size;
                    }
            } else return null;
            Bitmap best=null;
            if(thumbs!=null) {
                // Prefer a local decoded medium thumbnail over a blurred embedded stripped thumbnail.
                java.util.ArrayList<TLRPC.PhotoSize> ordered=new java.util.ArrayList<>(thumbs);
                ordered.sort((a,b)->Integer.compare(Math.max(b.w,b.h),Math.max(a.w,a.h)));
                for(TLRPC.PhotoSize s:ordered) {
                    if(s.location==null || s.location.key!=null || s.size<=0 || s.size>2L*1024*1024 ||
                       s instanceof TLRPC.TL_photoStrippedSize)continue;
                    File cached=locate(account,s,s.location.volume_id,s.location.dc_id+(s.location.local_id<<16),
                        FileLoader.MEDIA_DIR_IMAGE,s.size,2L*1024*1024);
                    if(cached!=null && (best=decodeThumbnail(cached,null))!=null)break;
                }
                if(best==null) for(TLRPC.PhotoSize s:ordered) {
                    if(s instanceof TLRPC.TL_photoCachedSize && s.bytes!=null && s.bytes.length<=2*1024*1024) {
                        best=decodeThumbnail(null,s.bytes);
                    } else if(s instanceof TLRPC.TL_photoStrippedSize && s.bytes!=null && s.bytes.length>=3 &&
                              s.bytes.length<=REFERENCE_LIMIT) {
                        best=ImageLoader.getStrippedPhotoBitmap(s.bytes,null);
                    }
                    if(best!=null)break;
                }
            }
            // A complete file may already exist in the normal cache. Do not request it.
            File local=openReference(account,encoded,false).file;
            if(best==null && local!=null && local.length()<=FILE_LIMIT) {
                if(photo) best=decodeThumbnail(local,null);
                else if(video && Build.VERSION.SDK_INT>=27) {
                    MediaMetadataRetriever retriever=new MediaMetadataRetriever();
                    try {
                        retriever.setDataSource(local.getAbsolutePath());
                        int w=Math.max(1,width),h=Math.max(1,height);
                        double ratio=Math.min(1d,512d/Math.max(w,h));
                        best=retriever.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            Math.max(1,(int)(w*ratio)),Math.max(1,(int)(h*ratio)));
                    } catch(Exception ignored) {} finally { try { retriever.release(); } catch(Exception ignored) {} }
                }
            }
            return new UltraTelMessageHistory.MediaPreview(best,width,height,duration,size,local!=null);
        } catch(Exception ignored) { return null; } finally { if(sd!=null)sd.cleanup(); }
    }
    private static Bitmap decodeThumbnail(File file,byte[] bytes) {
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        if(file!=null)BitmapFactory.decodeFile(file.getAbsolutePath(),bounds);
        else if(bytes!=null)BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
        if(bounds.outWidth<=0 || bounds.outHeight<=0)return null;
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inSampleSize=UltraTelHistoryPresentation.sampleSize(bounds.outWidth,bounds.outHeight);
        return file!=null?BitmapFactory.decodeFile(file.getAbsolutePath(),opts):
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
    }

    private static File directory(int account,long user) {
        return new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(),
            UltraTelMessageHistory.keyName(account,user)+"_media");
    }
    private static File previewDir(int account,long user) {
        return new File(new File(ApplicationLoader.applicationContext.getCacheDir(),"ultratel_history_preview"),
            UltraTelMessageHistory.keyName(account,user));
    }
    private static boolean validId(String s) {
        return s!=null && s.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    }
    private static AtomicFile asset(int account,long user,String id) {
        if(!validId(id))throw new IllegalArgumentException("bad id");
        return new AtomicFile(new File(directory(account,user),id+".bin"));
    }
    static String capture(int account,long user,Candidate c) {
        if(c==null || c.source==null || c.bytes<=0 || c.bytes>FILE_LIMIT)return null;
        String id=UUID.randomUUID().toString();
        AtomicFile target=asset(account,user,id);
        FileOutputStream out=null;
        try {
            if(fullFile(c.source,c.bytes)==null)return null;
            if(!directory(account,user).isDirectory()&&!directory(account,user).mkdirs())return null;
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,UltraTelMessageHistory.key(account,user,true));
            byte[] iv=cipher.getIV();
            if(iv.length!=12)return null;
            out=target.startWrite();
            out.write(1);out.write(iv);
            try(FileInputStream in=new FileInputStream(c.source)) {
                byte[] buf=new byte[65536]; int n; long total=0;
                while((n=in.read(buf))!=-1) {
                    total+=n;
                    if(total>c.bytes || total>FILE_LIMIT)throw new IllegalStateException("size changed");
                    byte[] part=cipher.update(buf,0,n);
                    if(part!=null)out.write(part);
                }
                if(total!=c.bytes)throw new IllegalStateException("partial file");
                out.write(cipher.doFinal());
            }
            target.finishWrite(out);
            return id;
        }catch(Exception ignored){
            if(out!=null)target.failWrite(out);
            target.delete();
            return null;
        }
    }
    static void remove(int account,long user,String id) {
        if(validId(id))asset(account,user,id).delete();
    }
    static void prune(int account,long user,Set<String> retained) {
        File[] files=directory(account,user).listFiles();
        if(files==null)return;
        Set<String> allowed=new HashSet<>();
        for(String id:retained)if(validId(id)){allowed.add(id+".bin");allowed.add(id+".bin.bak");allowed.add(id+".bin.new");}
        for(File f:files)if(f.isFile()&&!allowed.contains(f.getName()))f.delete();
    }
    static void clearPreview(int account,long user) {
        File dir=previewDir(account,user);
        File[] files=dir.listFiles();
        if(files!=null)for(File f:files)if(f.isFile())f.delete();
        dir.delete();
    }
    static void erase(int account,long user) {
        prune(account,user,new HashSet<>());
        directory(account,user).delete();
        clearPreview(account,user);
    }
    private static String extension(String name,String mime) {
        int i=name==null?-1:name.lastIndexOf('.');
        String ext=i>=0?name.substring(i+1).toLowerCase(java.util.Locale.ROOT):"";
        if(!ext.matches("[a-z0-9]{1,8}"))ext=MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        if(ext==null || !ext.matches("[a-z0-9]{1,8}") ||
            ext.matches("apk|apks|xapk|dex|exe|msi|bat|cmd|sh|js|jar|html|htm|svg"))return "bin";
        return ext;
    }
    private static boolean safeMime(String mime) {
        return mime!=null && !mime.equals("application/vnd.android.package-archive") && !mime.equals("text/html") &&
            !mime.equals("image/svg+xml") && !mime.contains("javascript") && !mime.contains("executable");
    }
    static File open(int account,long user,String id,String name,String mime,long size) {
        if(!validId(id) || size<=0 || size>FILE_LIMIT || !safeMime(mime))return null;
        clearPreview(account,user);
        File dir=previewDir(account,user);
        if(!dir.isDirectory() && !dir.mkdirs())return null;
        File out=new File(dir,UUID.randomUUID().toString()+"."+extension(name,mime));
        try(FileInputStream in=asset(account,user,id).openRead();FileOutputStream result=new FileOutputStream(out)){
            if(in.read()!=1)throw new IllegalStateException("bad version");
            byte[] iv=new byte[12];
            int offset=0,n;
            while(offset<iv.length&&(n=in.read(iv,offset,iv.length-offset))>0)offset+=n;
            if(offset!=iv.length)throw new IllegalStateException("invalid iv");
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,UltraTelMessageHistory.key(account,user,false),new GCMParameterSpec(128,iv));
            byte[] buf=new byte[65536];long total=0, written=0;
            while((n=in.read(buf))!=-1){
                total+=n;
                if(total>size+16)throw new IllegalStateException("invalid length");
                byte[] part=cipher.update(buf,0,n);
                if(part!=null){written+=part.length;result.write(part);}
            }
            byte[] finalBytes=cipher.doFinal();written+=finalBytes.length;result.write(finalBytes);
            if(total!=size+16 || written!=size)throw new IllegalStateException("invalid length");
            return out; // available only after GCM authentication succeeds
        }catch(Exception ignored){
            out.delete();
            return null;
        }
    }
}
