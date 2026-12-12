package com.paperscan.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode;
import com.tom_roush.pdfbox.util.Matrix;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class SearchablePdf {
    interface Progress { void update(String message); }
    private SearchablePdf(){}
    static void generate(Context context,File dir,int count,File target,String lang,Progress progress)throws Exception {
        if(count<1||count>20)throw new IOException("Invalid page count");
        PDFBoxResourceLoader.init(context.getApplicationContext());
        OcrEngine recognizer=new OcrEngine(context,lang);
        StringBuilder recognized=new StringBuilder();
        File textTemp=new File(dir,"pdf-ocr.tmp");
        try(PDDocument doc=new PDDocument()){
            com.tom_roush.pdfbox.pdmodel.font.PDFont font;
            try(InputStream in=context.getAssets().open("ocr/DejaVuSans.ttf")){font=com.tom_roush.pdfbox.pdmodel.font.PDType0Font.load(doc,in); }
            for(int i=0;i<count;i++){
                progress.update("Creating searchable PDF · page "+(i+1)+" of "+count);
                File jpg=new File(dir,String.format(Locale.US,"page-%03d.jpg",i+1));
                PDImageXObject image;
                try(InputStream in=new FileInputStream(jpg)){image=JPEGFactory.createFromStream(doc,in);}
                float scale=792f/Math.max(image.getWidth(),image.getHeight());
                float width=image.getWidth()*scale,height=image.getHeight()*scale;
                PDPage page=new PDPage(new PDRectangle(width,height));doc.addPage(page);
                Bitmap bitmap=decode(jpg);
                if(bitmap==null)throw new IOException("Cannot decode page "+(i+1));
                try{
                    OcrEngine.Result result=recognizer.read(bitmap);
                    if(i>0)recognized.append("\n\n");recognized.append(result.text);
                    float sx=width/bitmap.getWidth(),sy=height/bitmap.getHeight();
                    try(PDPageContentStream cs=new PDPageContentStream(doc,page)){
                        cs.drawImage(image,0,0,width,height);
                        cs.beginText();cs.setRenderingMode(RenderingMode.NEITHER);
                        for(OcrEngine.Line line:result.lines){
                            Rect box=line.box;
                            String value=encodable(line.text,font);if(box==null||box.width()<=0||box.height()<=0||value.trim().isEmpty())continue;
                            float fontSize=Math.max(1f,box.height()*sy*0.80f);
                            float natural=font.getStringWidth(value)*fontSize/1000f;
                            if(natural<=0)continue;
                            float xScale=box.width()*sx/natural;
                            cs.setFont(font,fontSize);
                            cs.setTextMatrix(new Matrix(xScale,0,0,1,box.left*sx,height-box.bottom*sy+fontSize*0.18f));
                            cs.showText(value);
                        }
                        cs.endText();
                    }
                }finally{bitmap.recycle();}
            }
            doc.getDocumentInformation().setTitle("PaperScan");
            doc.getDocumentInformation().setCreator("PaperScan OCR");
            doc.save(target);
            try(FileOutputStream out=new FileOutputStream(textTemp)){out.write(recognized.toString().getBytes(StandardCharsets.UTF_8));}
            if(!textTemp.renameTo(new File(dir,"pdf-ocr.txt")))throw new IOException("Cannot save OCR index");
        }finally{recognizer.close();textTemp.delete();}
    }
    private static Bitmap decode(File file){
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getAbsolutePath(),o);
        int sample=1;while(Math.max(o.outWidth,o.outHeight)/sample>3200)sample*=2;
        o.inJustDecodeBounds=false;o.inSampleSize=sample;return BitmapFactory.decodeFile(file.getAbsolutePath(),o);
    }
    private static String encodable(String value,com.tom_roush.pdfbox.pdmodel.font.PDFont font)throws IOException{
        StringBuilder b=new StringBuilder();
        for(int offset=0;offset<value.length();){
            int cp=value.codePointAt(offset);offset+=Character.charCount(cp);
            if(Character.isISOControl(cp)){b.append(' ');continue;}
            String c=new String(Character.toChars(cp));
            try{font.getStringWidth(c);b.append(c);}
            catch(IllegalArgumentException unsupported){b.append(' ');}
        }
        return b.toString();
    }
}
