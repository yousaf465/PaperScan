package com.paperscan.android;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.googlecode.tesseract.android.TessBaseAPI;
import java.io.*;
import java.util.*;
import java.util.regex.*;

final class OcrEngine implements AutoCloseable {
 static final class Line { final String text; final Rect box; Line(String t,Rect b){text=t;box=b;} }
 static final class Result { String text=""; final List<Line> lines=new ArrayList<>(); }
 private TextRecognizer latin;
 private TessBaseAPI tess;
 OcrEngine(Context context,String lang)throws IOException {
   if("eng".equals(lang)){latin=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);return;}
   File root=new File(context.getFilesDir(),"ocr-models-v2"), data=new File(root,"tessdata");
   if(!data.isDirectory()&&!data.mkdirs())throw new IOException("Cannot create OCR model directory");
   for(String code:lang.split("\\+")){
     File dest=new File(data,code+".traineddata");
     if(!dest.isFile()||dest.length()==0){
       File tmp=new File(data,code+".tmp");
       try(InputStream in=context.getAssets().open("ocr/"+code+".traineddata");OutputStream out=new FileOutputStream(tmp)){
         byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
       }
       if(!tmp.renameTo(dest))throw new IOException("Cannot install OCR model");
     }
   }
   tess=new TessBaseAPI();
   if(!tess.init(root.getAbsolutePath()+File.separator,lang,TessBaseAPI.OEM_LSTM_ONLY)){tess.recycle();tess=null;throw new IOException("Cannot initialize Urdu OCR");}
   tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
 }
 Result read(Bitmap bitmap)throws Exception{
   Result r=new Result();
   if(latin!=null){
     Text t=Tasks.await(latin.process(InputImage.fromBitmap(bitmap,0)));r.text=t.getText();
     for(Text.TextBlock b:t.getTextBlocks())for(Text.Line l:b.getLines())r.lines.add(new Line(l.getText(),l.getBoundingBox()));
   }else{
     tess.setImage(bitmap);
     try{
       r.text=tess.getUTF8Text();if(r.text==null)r.text="";
       com.googlecode.tesseract.android.ResultIterator it=tess.getResultIterator();
       if(it!=null){
         int level=TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
         try{it.begin();do{String value=it.getUTF8Text(level);Rect box=it.getBoundingRect(level);if(value!=null&&box!=null)r.lines.add(new Line(value.trim(),box));}while(it.next(level));}finally{it.delete();}
       }
     }finally{tess.clear();}
   }
   return r;
 }
 public void close(){if(latin!=null)latin.close();if(tess!=null)tess.recycle();}
}
