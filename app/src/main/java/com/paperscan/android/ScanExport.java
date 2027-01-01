package com.paperscan.android;

import android.content.Context;
import android.graphics.*;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.image.*;
import java.io.*;
import java.util.List;

final class ScanExport {
    static final int LIMIT=1000000;

    static int nextEdge(int edge,long bytes){
        return Math.max(320,(int)(edge*Math.min(.85,Math.sqrt(920000.0/bytes))));
    }

    static void pdf(Context context,List<File> pages,File target,boolean limited)throws IOException{
        PDFBoxResourceLoader.init(context.getApplicationContext());
        int edge=2200,quality=84;
        while(true){
            try(PDDocument doc=new PDDocument()){
                for(File file:pages){
                    Bitmap bitmap=scaled(file,edge,false);
                    ByteArrayOutputStream data=new ByteArrayOutputStream();
                    try{
                        if(!bitmap.compress(Bitmap.CompressFormat.JPEG,quality,data))
                            throw new IOException("Cannot compress page");
                    }finally{bitmap.recycle();}
                    PDImageXObject image=JPEGFactory.createFromStream(doc,new ByteArrayInputStream(data.toByteArray()));
                    float scale=792f/Math.max(image.getWidth(),image.getHeight());
                    float w=image.getWidth()*scale,h=image.getHeight()*scale;
                    PDPage page=new PDPage(new PDRectangle(w,h));
                    doc.addPage(page);
                    try(PDPageContentStream stream=new PDPageContentStream(doc,page)){
                        stream.drawImage(image,0,0,w,h);
                    }
                }
                doc.save(target);
            }
            if(target.length()==0)throw new IOException("Empty PDF");
            if(!limited||target.length()<LIMIT)return;
            if(edge==320&&quality<=32)throw new IOException("Cannot fit these pages under 1 MB. Select fewer scans.");
            edge=nextEdge(edge,target.length());
            quality=Math.max(32,quality-9);
        }
    }

    private static BitmapFactory.Options bounds(File file)throws IOException{
        BitmapFactory.Options o=new BitmapFactory.Options();
        o.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(file.getPath(),o);
        if(o.outWidth<=0||o.outHeight<=0)throw new IOException("Unreadable scan page");
        return o;
    }

    private static Bitmap scaled(File file,int limit,boolean byWidth)throws IOException{
        BitmapFactory.Options o=bounds(file);
        int dimension=byWidth?o.outWidth:Math.max(o.outWidth,o.outHeight);
        o.inSampleSize=1;
        while(dimension/o.inSampleSize>limit*2)o.inSampleSize*=2;
        o.inJustDecodeBounds=false;
        Bitmap b=BitmapFactory.decodeFile(file.getPath(),o);
        if(b==null)throw new IOException("Cannot decode scan");
        dimension=byWidth?b.getWidth():Math.max(b.getWidth(),b.getHeight());
        if(dimension<=limit)return b;
        double ratio=(double)limit/dimension;
        Bitmap result=Bitmap.createScaledBitmap(b,Math.max(1,(int)Math.round(b.getWidth()*ratio)),
            Math.max(1,(int)Math.round(b.getHeight()*ratio)),true);
        if(result!=b)b.recycle();
        return result;
    }

    static void jpeg(List<File> pages,File target)throws IOException{
        double[] ratios=new double[pages.size()];
        double sum=0;
        for(int i=0;i<ratios.length;i++){
            BitmapFactory.Options o=bounds(pages.get(i));
            ratios[i]=(double)o.outHeight/o.outWidth;
            sum+=ratios[i];
        }
        int width=(int)Math.min(2000,Math.min(Math.sqrt(12000000/sum),30000/sum));
        if(width<160)throw new IOException("Select fewer pages for one JPEG");
        int height=0;
        for(double r:ratios)height+=Math.max(1,(int)Math.round(width*r));
        Bitmap strip=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        try(FileOutputStream out=new FileOutputStream(target)){
            Canvas canvas=new Canvas(strip);
            Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
            int y=0;
            for(int i=0;i<ratios.length;i++){
                int bottom=y+Math.max(1,(int)Math.round(width*ratios[i]));
                Bitmap b=scaled(pages.get(i),width,true);
                try{canvas.drawBitmap(b,null,new Rect(0,y,width,bottom),paint);}
                finally{b.recycle();}
                y=bottom;
            }
            if(!strip.compress(Bitmap.CompressFormat.JPEG,90,out))throw new IOException("Cannot save JPEG");
        }finally{strip.recycle();}
    }
}
