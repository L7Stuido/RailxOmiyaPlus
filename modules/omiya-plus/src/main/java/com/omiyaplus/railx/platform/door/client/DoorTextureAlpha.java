package com.omiyaplus.railx.platform.door.client;

import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;

/** CPU-only, built once per texture. A shared atlas does not make every face translucent. */
final class DoorTextureAlpha {
    private final int width,height;
    private final int[] partial;

    DoorTextureAlpha(byte[] png){
        try {
            BufferedImage image=ImageIO.read(new ByteArrayInputStream(png));
            if(image==null)throw new IOException("Invalid door PNG");
            width=image.getWidth();height=image.getHeight();partial=new int[(width+1)*(height+1)];
            for(int y=0;y<height;y++){
                int row=0;
                for(int x=0;x<width;x++){
                    int alpha=image.getRGB(x,y)>>>24;if(alpha>0&&alpha<255)row++;
                    partial[(y+1)*(width+1)+x+1]=partial[y*(width+1)+x+1]+row;
                }
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
    }

    boolean translucent(float u0,float v0,float u1,float v1){
        // UV maxima are exclusive so the next palette swatch cannot classify this face.
        // Degenerate UVs deliberately sample one texel, as Minecraft's nearest filter does.
        int[] xs=span(u0,u1,width),ys=span(v0,v1,height);
        for(int x=0;x<xs.length;x+=2)for(int y=0;y<ys.length;y+=2)
            if(sum(xs[x],ys[y],xs[x+1],ys[y+1])>0)return true;
        return false;
    }
    private int sum(int x0,int y0,int x1,int y1){
        int stride=width+1;
        return partial[y1*stride+x1]-partial[y0*stride+x1]-partial[y1*stride+x0]+partial[y0*stride+x0];
    }
    private static int[] span(float a,float b,int size){
        double lo=Math.min(a,b)*(double)size,hi=Math.max(a,b)*(double)size;
        double start=Math.floor(lo),end=Math.max(start+1,Math.ceil(hi));
        if(end-start>=size)return new int[]{0,size};
        int first=(int)(((start%size)+size)%size),length=(int)(end-start);
        return first+length<=size?new int[]{first,first+length}:new int[]{first,size,0,first+length-size};
    }
}
