package com.grandeur5w.activesound;

import android.content.Context;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import org.json.JSONObject;

/** Unchanged catalog/photo assets, verified in place. Never extracts into /data. */
final class StudioAssets {
    private static StudioAssets instance;
    private final File file;
    private final long bytes,modified;
    private final ZipFile zip;

    StudioAssets(JSONObject descriptor,LinkedHashMap<String,File> roots)throws Exception {
        String name=descriptor.getString("fileName");
        String hash=descriptor.getString("sha256");
        bytes=descriptor.getLong("bytes");
        if(descriptor.getInt("schemaVersion")!=1||!name.matches("studio-assets-[a-f0-9]{16}\\.zip")
                ||!hash.matches("[a-f0-9]{64}")||bytes<=0)throw new IOException("화면 자료 명세 오류");
        File chosen=null;
        for(File root:roots.values()) {
            File candidate=new File(root,name);
            if(candidate.isFile()&&candidate.canRead()){chosen=candidate;break;}
        }
        if(chosen==null)throw new IOException("화면·차종 자료가 없습니다. 설치 명령으로 자료를 복사한 뒤 앱을 다시 열어주세요.");
        file=chosen;modified=file.lastModified();checkCurrent();
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        InputStream in=new BufferedInputStream(new FileInputStream(file));
        try{byte[] block=new byte[128*1024];int n;while((n=in.read(block))!=-1)digest.update(block,0,n);}
        finally{in.close();}
        if(!hash.equals(SoundPack.hex(digest.digest())))throw new IOException("화면 자료 SHA-256 불일치");
        ZipFile opened=new ZipFile(file);
        try {
            HashSet<String> names=new HashSet<String>();
            Enumeration<? extends ZipEntry> all=opened.entries();
            while(all.hasMoreElements()) {
                ZipEntry e=all.nextElement();
                if(!validPath(e.getName())||!names.add(e.getName())||e.isDirectory()
                        ||e.getSize()<1||e.getSize()>128L*1024*1024
                        ||(e.getMethod()!=ZipEntry.STORED&&e.getMethod()!=ZipEntry.DEFLATED))
                    throw new IOException("화면 자료 ZIP 형식 오류");
            }
            if(names.size()!=descriptor.getInt("entryCount"))throw new IOException("화면 자료 개수 불일치");
            checkCurrent();zip=opened;opened=null;
        }finally{if(opened!=null)opened.close();}
    }
    static boolean validPath(String path) {
        return path!=null&&(path.startsWith("library/")||path.startsWith("images/"))
                &&!path.contains("..")&&!path.contains("\\")&&!path.contains("//")&&!path.endsWith("/");
    }
    private void checkCurrent()throws IOException {
        SoundPack.requireCanonical(file);
        if(!file.isFile()||!file.canRead()||file.length()!=bytes||file.lastModified()!=modified)
            throw new IOException("화면 자료 연결이 바뀌었습니다. 저장소를 연결하고 앱을 다시 열어주세요.");
    }
    synchronized InputStream read(String path)throws IOException {
        if(!validPath(path))throw new IOException("화면 자료 경로 오류");
        checkCurrent();ZipEntry entry=zip.getEntry(path);
        if(entry==null)throw new IOException("화면 자료 누락: "+path);
        return zip.getInputStream(entry);
    }
    static synchronized InputStream open(Context context,String path)throws Exception {
        if("images/branding/studio.png".equals(path))return context.getAssets().open(path);
        if(instance!=null) {
            try{return instance.read(path);}
            catch(IOException failure){
                try{instance.checkCurrent();}
                catch(IOException stale){
                    try{instance.close();}catch(IOException ignored){}
                    instance=null;
                }
                if(instance!=null)throw failure;
            }
        }
        if(instance==null) {
            InputStream in=context.getAssets().open("library/studio-assets.json");
            JSONObject descriptor;
            try{descriptor=new JSONObject(new String(LabWave.bytes(in),"UTF-8"));}finally{in.close();}
            instance=new StudioAssets(descriptor,SoundPack.defaultRoots());
        }
        return instance.read(path);
    }
    static byte[] bytes(Context context,String path)throws Exception {
        InputStream in=open(context,path);
        try{return LabWave.bytes(in);}finally{in.close();}
    }
    synchronized void close()throws IOException{zip.close();}
}
