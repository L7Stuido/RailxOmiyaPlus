package com.omiyaplus.railx.platform.door;

import java.nio.file.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Content-addressed immutable assets. Server copies live under the world, client copies under game dir. */
public final class DoorAssets {
    public static final int MAX_BYTES=3*1024*1024, CHUNK=28*1024;
    private static final Map<String,DoorModel> MODELS=new ConcurrentHashMap<>();
    private static final Map<String,byte[]> BUILTINS=new ConcurrentHashMap<>();
    private static final Set<String> VALIDATED=ConcurrentHashMap.newKeySet();
    private static String key(Path root,String id,boolean sound){return root.toAbsolutePath().normalize()+"/"+id+"/"+sound;}
    public static boolean validated(Path root,String id,boolean sound){
        return !sound&&id.startsWith("builtin:")&&model(id)!=null||VALIDATED.contains(key(root,id,sound));
    }
    public static final ThreadPoolExecutor IO=new ThreadPoolExecutor(1,1,30,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(16),r->{var t=new Thread(r,"Omiya platform assets");t.setDaemon(true);return t;},
        new ThreadPoolExecutor.AbortPolicy());
    private DoorAssets(){}
    public static String hash(byte[] bytes){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    public static void builtins(){
        for(String type:List.of("end","middle","ss43_middle","ss43_end","ss43_end2")){
            String id="builtin:"+type;if(MODELS.containsKey(id))continue;
            try(var in=DoorAssets.class.getResourceAsStream("/assets/railxomiyaplus/platform_doors/"+type+".bbmodel")){
                if(in==null)throw new IllegalStateException("Missing built-in door "+type);
                byte[] bytes=in.readAllBytes();BUILTINS.put(id,bytes);MODELS.put(id,DoorModel.parse(bytes));
            }catch(IOException e){throw new IllegalStateException(e);}
        }
    }
    public static DoorModel model(String id){
        if(id.startsWith("station:"))return com.omiyaplus.railx.station.StationModels.builtin(id);
        if(id.startsWith("builtin:")&&!MODELS.containsKey(id))builtins();return MODELS.get(id);}
    public static byte[] read(Path root,String id)throws IOException {
        if(id.startsWith("builtin:")){builtins();return BUILTINS.get(id);}
        DoorConfig.asset(id,true);
        var path=root.resolve(id+".bin");
        if(!Files.isRegularFile(path)||Files.size(path)>MAX_BYTES)throw new IOException("Missing/oversize asset "+id);
        byte[] bytes=Files.readAllBytes(path);
        if(!hash(bytes).equals(id))throw new IOException("Asset hash mismatch: "+id);return bytes;
    }
    public static void store(Path root,String id,byte[] bytes,boolean sound)throws IOException {
        if(bytes.length==0||bytes.length>MAX_BYTES||!hash(bytes).equals(id))throw new IOException("Asset hash/length mismatch");
        DoorModel parsed=null;
        if(sound)validateSound(bytes);else parsed=parseAsset(bytes);
        Files.createDirectories(root);Path tmp=Files.createTempFile(root,"upload-",".tmp");
        try {Files.write(tmp,bytes);try{Files.move(tmp,root.resolve(id+".bin"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,root.resolve(id+".bin"),StandardCopyOption.REPLACE_EXISTING);}}
        finally{Files.deleteIfExists(tmp);}
        if(parsed!=null)MODELS.put(id,parsed);
        VALIDATED.add(key(root,id,sound));
    }
    private static DoorModel parseAsset(byte[] bytes){
        if(com.omiyaplus.railx.station.StationModels.packaged(bytes)){
            var model=DoorModel.parseStation(bytes);
            com.omiyaplus.railx.station.StationModels.remember(hash(bytes),bytes);
            return model;
        }
        return DoorModel.parse(bytes);
    }
    public static void load(Path root,String id,boolean sound)throws IOException {
        if(id.isEmpty()||validated(root,id,sound))return;
        byte[] bytes=read(root,id);if(sound)validateSound(bytes);else MODELS.put(id,parseAsset(bytes));
        VALIDATED.add(key(root,id,sound));
    }
    /** Bounds Ogg pages, Vorbis format and sample duration before any client decoder sees it. */
    public static void validateSound(byte[] b) {
        if(b.length<64||b.length>2*1024*1024)throw new IllegalArgumentException("OGG 上限 2 MiB");
        int offset=0,channels=0,rate=0,pages=0,serial=0,sequence=0,headers=0;long samples=0;boolean vorbis=false,ended=false;
        var packet=new ByteArrayOutputStream();
        while(offset<b.length){
            if(offset+27>b.length||b[offset]!='O'||b[offset+1]!='g'||b[offset+2]!='g'||b[offset+3]!='S'||b[offset+4]!=0)
                throw new IllegalArgumentException("无效 OGG 页");
            int n=b[offset+26]&255,head=offset+27+n;if(head>b.length)throw new IllegalArgumentException("OGG 截断");
            int size=0;for(int i=0;i<n;i++)size+=b[offset+27+i]&255;if(head+size>b.length)throw new IllegalArgumentException("OGG 截断");
            var buf=java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            int flags=b[offset+5]&255,currentSerial=buf.getInt(offset+14),currentSequence=buf.getInt(offset+18);
            if(ended||(flags&~7)!=0||pages==0&&(flags&2)==0||pages>0&&((flags&2)!=0||currentSerial!=serial||currentSequence!=sequence+1))
                throw new IllegalArgumentException("OGG 必须是单个连续 Vorbis 流");
            serial=currentSerial;sequence=currentSequence;pages++;ended=(flags&4)!=0;
            int crc=0;for(int i=offset;i<head+size;i++){
                crc^=(i>=offset+22&&i<offset+26?0:b[i]&255)<<24;
                for(int bit=0;bit<8;bit++)crc=(crc<<1)^((crc&0x80000000)!=0?0x04c11db7:0);
            }
            if(crc!=buf.getInt(offset+22))throw new IllegalArgumentException("OGG 页校验和错误");
            int body=head;for(int i=0;i<n;i++){
                int count=b[offset+27+i]&255;
                if(headers<3)packet.write(b,body,count);body+=count;
                if(count<255&&headers<3){
                    byte[] header=packet.toByteArray();packet.reset();
                    if(header.length<7||header[0]!=(headers*2+1)||!new String(header,1,6,java.nio.charset.StandardCharsets.US_ASCII).equals("vorbis"))
                        throw new IllegalArgumentException("Vorbis 头不完整");
                    headers++;
                }
            }
            long granule=buf.getLong(offset+6);if(granule>=0)samples=Math.max(samples,granule);
            if(size>=30&&b[head]==1&&new String(b,head+1,6,java.nio.charset.StandardCharsets.US_ASCII).equals("vorbis")){
                vorbis=true;channels=b[head+11]&255;rate=buf.getInt(head+12);
            }
            offset=head+size;
        }
        if(!vorbis||headers!=3||!ended||channels<1||channels>2||rate<8000||rate>96000||samples<=0||samples>rate*30L)
            throw new IllegalArgumentException("仅支持 1/2 声道、最长 30 秒的 OGG Vorbis");
    }
}

