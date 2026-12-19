package studio.yingzao;

import android.content.*;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.function.IntConsumer;

final class Movie {
    static final int W=540,H=960;
    private final ContentResolver resolver;
    private final List<Uri> images;
    private final String[] lines;
    private final Uri music;
    private final Timeline time;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final int[] pixels=new int[W*H];
    private Bitmap source;
    private int last=-1;

    Movie(ContentResolver r,List<Uri> pictures,Uri audio,String text,int seconds){
        resolver=r; images=new ArrayList<>(pictures); music=audio;
        time=new Timeline(images.size(),seconds);
        lines=text.trim().isEmpty()?new String[0]:text.trim().split("\\s*\\n\\s*");
        time.caption(0,lines.length);
        for(String line:lines) if(line.codePointCount(0,line.length())>24)
            throw new IllegalArgumentException("字幕每行最多 24 字，请换行");
        paint.setTextAlign(Paint.Align.CENTER);
    }
    private static void check() throws InterruptedException {
        if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }
    private void draw(Canvas c,int frame) throws IOException {
        int k=time.image(frame);
        if(k!=last){
            if(source!=null) source.recycle();
            source=ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,images.get(k)),(d,info,s)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                float scale=Math.min(1f,1600f/Math.max(w,h));
                d.setTargetSize(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)));
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            last=k;
        }
        c.drawColor(Color.BLACK);
        float scale=Math.max((float)W/source.getWidth(),(float)H/source.getHeight())*time.zoom(frame);
        float x=(source.getWidth()*scale-W)/2,y=(source.getHeight()*scale-H)/2;
        paint.clearShadowLayer();
        c.drawBitmap(source,null,new RectF(-x,-y,W+x,H+y),paint);
        int i=time.caption(frame,lines.length);
        if(i>=0){
            paint.setTextSize(32); paint.setColor(Color.WHITE);
            paint.setTextSize(32*Math.min(1f,(W-48)/Math.max(1f,paint.measureText(lines[i]))));
            paint.setShadowLayer(6,0,2,Color.BLACK);
            c.drawText(lines[i],W/2f,H*.82f,paint);
        }
    }
    private static byte clamp(int v){return (byte)Math.min(255,Math.max(0,v));}
    private void fill(Bitmap bitmap,Image image){
        bitmap.getPixels(pixels,0,W,0,0,W,H);
        Image.Plane[] planes=image.getPlanes();
        ByteBuffer[] b=new ByteBuffer[3]; int[] row=new int[3],step=new int[3];
        for(int i=0;i<3;i++){
            b[i]=planes[i].getBuffer().slice(); row[i]=planes[i].getRowStride();step[i]=planes[i].getPixelStride();
        }
        for(int y=0;y<H;y++) for(int x=0;x<W;x++){
            int p=pixels[y*W+x],r=(p>>16)&255,g=(p>>8)&255,v=p&255;
            b[0].put(y*row[0]+x*step[0],clamp(16+((66*r+129*g+25*v+128)>>8)));
            if(((x|y)&1)==0){
                b[1].put(y/2*row[1]+x/2*step[1],clamp(128+((-38*r-74*g+112*v+128)>>8)));
                b[2].put(y/2*row[2]+x/2*step[2],clamp(128+((112*r-94*g-18*v+128)>>8)));
            }
        }
    }
    Uri save(IntConsumer progress) throws Exception {
        ContentValues values=new ContentValues();
        values.put("display_name","Yingzao-"+System.currentTimeMillis()+".mp4");
        values.put("mime_type","video/mp4"); values.put("relative_path","Movies/Yingzao"); values.put("is_pending",1);
        Uri uri=Objects.requireNonNull(resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values));
        boolean success=false;
        try{
            try(ParcelFileDescriptor fd=Objects.requireNonNull(resolver.openFileDescriptor(uri,"rw"))){
                MediaMuxer mux=new MediaMuxer(fd.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                try{encode(mux,progress);}finally{mux.release();}
            }
            check(); values.clear(); values.put("is_pending",0);
            if(resolver.update(uri,values,null,null)!=1) throw new IOException("相册保存失败");
            success=true; return uri;
        }finally{
            if(source!=null) source.recycle();
            if(!success) resolver.delete(uri,null,null);
        }
    }
    private void encode(MediaMuxer mux,IntConsumer progress) throws Exception {
        MediaExtractor audio=new MediaExtractor();
        try{
            int track=-1;
            if(music!=null){
                try(ParcelFileDescriptor p=Objects.requireNonNull(resolver.openFileDescriptor(music,"r"))){audio.setDataSource(p.getFileDescriptor());}
                for(int i=0;i<audio.getTrackCount();i++){
                    MediaFormat f=audio.getTrackFormat(i);
                    if("audio/mp4a-latm".equals(f.getString(MediaFormat.KEY_MIME)) && f.containsKey("csd-0")){
                        audio.selectTrack(i);track=mux.addTrack(f);break;
                    }
                }
                if(track<0) throw new IOException("请选择含 AAC 音轨的 M4A / MP4");
            }
            MediaFormat format=MediaFormat.createVideoFormat("video/avc",W,H);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            format.setInteger(MediaFormat.KEY_FRAME_RATE,Timeline.FPS);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
            format.setInteger(MediaFormat.KEY_BIT_RATE,2400000);
            MediaCodec codec=MediaCodec.createEncoderByType("video/avc");
            try{
                codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start();
                pump(codec,mux,progress);codec.stop();
            }finally{codec.release();}
            if(track>=0){
                ByteBuffer buf=ByteBuffer.allocateDirect(262144);
                MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
                long start=audio.getSampleTime(),prev=-1;
                if(start<0) throw new IOException("音轨为空");
                while(audio.getSampleTime()>=start){
                    check(); long pts=audio.getSampleTime()-start;
                    if(pts>=time.frames*1000000L/Timeline.FPS) break;
                    if(pts<=prev) throw new IOException("音轨时间戳异常");
                    prev=pts;buf.clear();int size=audio.readSampleData(buf,0);
                    if(size<0) break;
                    info.set(0,size,pts,MediaCodec.BUFFER_FLAG_KEY_FRAME); mux.writeSampleData(track,buf,info);
                    if(!audio.advance()) break;
                }
            }
            mux.stop();
        }finally{audio.release();}
    }
    private void pump(MediaCodec codec,MediaMuxer mux,IntConsumer progress) throws Exception {
        Bitmap bitmap=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888); Canvas canvas=new Canvas(bitmap);
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        int video=-1,frame=0,written=0; boolean sent=false;
        long lastWork=SystemClock.elapsedRealtime();
        try{
            while(true){
                check();
                if(SystemClock.elapsedRealtime()-lastWork>15000) throw new IOException("编码器响应超时");
                int in=sent?-1:codec.dequeueInputBuffer(5000);
                if(in>=0){
                    if(frame<time.frames){
                        draw(canvas,frame);
                        Image image=codec.getInputImage(in);
                        if(image==null) throw new IOException("本机编码器不支持 YUV 输入");
                        fill(bitmap,image);
                        codec.queueInputBuffer(in,0,W*H*3/2,time.us(frame),0);
                        frame++; if(frame%6==0)progress.accept(frame*99/time.frames);
                    }else{
                        codec.queueInputBuffer(in,0,0,frame*1000000L/Timeline.FPS,MediaCodec.BUFFER_FLAG_END_OF_STREAM);sent=true;
                    }
                    lastWork=SystemClock.elapsedRealtime();
                }
                int out=codec.dequeueOutputBuffer(info,in<0?5000:0);
                if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    video=mux.addTrack(codec.getOutputFormat());mux.start();
                }else if(out>=0){
                    try{
                        if(info.size>0 && (info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                            mux.writeSampleData(video,Objects.requireNonNull(codec.getOutputBuffer(out)),info);written++;
                        }
                    }finally{codec.releaseOutputBuffer(out,false);}
                    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0) break;
                    lastWork=SystemClock.elapsedRealtime();
                }
            }
            if(written!=time.frames) throw new IOException("帧数校验失败："+written+"/"+time.frames);
        }finally{bitmap.recycle();}
    }
}