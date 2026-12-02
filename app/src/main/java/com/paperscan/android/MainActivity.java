package com.paperscan.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.*;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int SCAN = 100, SAVE = 101;
    private static final int BG = 0xfff4f7f5, INK = 0xff182c28, MUTED = 0xff516760, GREEN = 0xff176b60;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private File session;
    private int pageCount, page;
    private boolean busy;
    private String pendingKind, pendingText;
    private int pendingPage;
    private String pendingSession;
    private Bitmap previewBitmap;
    private TextView status, pageLabel, empty, subtitle;
    private ImageView preview;
    private EditText ocrText;
    private Button scanButton, prev, next, jpeg, png, pdf, recognize, copy, txt, clear;
    private ProgressBar progress;
    private LinearLayout content;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("scanner", MODE_PRIVATE);
        restoreScan();
        if (state != null) {
            page = Math.max(0, Math.min(state.getInt("page"), pageCount - 1));
            pendingKind = state.getString("pendingKind");
            pendingPage = state.getInt("pendingPage");
            pendingSession = state.getString("pendingSession");
            pendingText = state.getString("pendingText");
        }
        buildUi();
        if (session != null) loadSavedText();
        showPage();
        status.setText(pageCount == 0 ? "Ready to scan" : "Last scan restored");
    }

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable(); g.setColor(fill); g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke); return g;
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView v = new TextView(this); v.setText(value); v.setTextSize(size); v.setTextColor(color);
        if (bold) v.setTypeface(null, Typeface.BOLD); return v;
    }
    private void add(View v, int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(gap); content.addView(v, p);
    }
    private Button button(String label, boolean primary, View.OnClickListener action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setTextSize(14);
        b.setMinHeight(dp(48)); b.setPadding(dp(8), dp(8), dp(8), dp(8));
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{0xff81918b, primary ? Color.WHITE : GREEN}));
        b.setBackground(rounded(primary ? GREEN : Color.WHITE, 12, primary ? 0 : 0xffd4e0da));
        b.setOnClickListener(action); return b;
    }
    private LinearLayout row(Button... buttons) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < buttons.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
            if (i != 0) p.leftMargin = dp(8); r.addView(buttons[i], p);
        }
        return r;
    }
    private void buildUi() {
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(BG);
        content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(16), dp(18), dp(24)); scroll.addView(content);
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom)); return insets;
            });
        } else { scroll.setFitsSystemWindows(true); }
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 30) scroll.requestApplyInsets();
        add(text("PAPER / SCAN", 13, GREEN, true), 0);
        add(text("Document scanner", 29, INK, true), 5);
        subtitle = text("Auto crop  ·  Multi-page  ·  English OCR", 14, MUTED, false); add(subtitle, 4);
        scanButton = button("+  Scan document / import", true, v -> startScan()); add(scanButton, 18);
        LinearLayout statusRow = new LinearLayout(this); statusRow.setGravity(Gravity.CENTER_VERTICAL);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall); progress.setVisibility(View.GONE);
        statusRow.addView(progress, new LinearLayout.LayoutParams(dp(22), dp(22)));
        status = text("Ready to scan", 13, MUTED, false); status.setPadding(dp(6),0,0,0);
        statusRow.addView(status, new LinearLayout.LayoutParams(0, -2, 1)); add(statusRow, 8);
        FrameLayout frame = new FrameLayout(this); frame.setBackground(rounded(Color.WHITE, 14, 0xffd4e0da));
        preview = new ImageView(this); preview.setScaleType(ImageView.ScaleType.FIT_CENTER); preview.setContentDescription("Scanned document preview");
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(-1,-1); ip.setMargins(dp(12),dp(12),dp(12),dp(12)); frame.addView(preview,ip);
        empty = text("No document yet\nTap Scan to get started", 16, MUTED, false); empty.setGravity(Gravity.CENTER); frame.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, dp(300)); fp.topMargin = dp(12); content.addView(frame,fp);
        pageLabel = text("No pages", 14, INK, true); pageLabel.setGravity(Gravity.CENTER); add(pageLabel, 8);
        prev = button("‹ Previous", false, v -> { if (page > 0) {page--; showPage();} });
        next = button("Next ›", false, v -> { if (page + 1 < pageCount) {page++; showPage();} }); add(row(prev,next),6);
        add(text("Export", 19, INK, true), 18);
        add(text("Images: current page. PDF: all scanned pages.", 13, MUTED, false), 4);
        jpeg = button("JPEG", false, v -> requestSave("jpeg")); png = button("PNG", false, v -> requestSave("png"));
        pdf = button("PDF", false, v -> requestSave("pdf")); add(row(jpeg,png,pdf), 8);
        add(text("English text recognition", 19, INK, true), 20);
        recognize = button("Recognize text · all pages", true, v -> runOcr()); add(recognize, 8);
        ocrText = new EditText(this); ocrText.setTextSize(15); ocrText.setTextColor(INK); ocrText.setHint("Recognized text appears here. You can edit it before exporting.");
        ocrText.setGravity(Gravity.TOP | Gravity.START); ocrText.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ocrText.setMinLines(5); ocrText.setMaxLines(10); ocrText.setPadding(dp(12),dp(12),dp(12),dp(12)); ocrText.setBackground(rounded(Color.WHITE,12,0xffd4e0da)); add(ocrText,8);
        ocrText.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) { if (copy != null) refreshControls(); }
            public void afterTextChanged(android.text.Editable e) {}
        });
        copy = button("Copy text", false, v -> { ClipboardManager cm = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE); cm.setPrimaryClip(ClipData.newPlainText("Scanned text",ocrText.getText().toString())); toast("Text copied"); });
        txt = button("Save TXT", false, v -> requestSave("txt")); add(row(copy,txt),8);
        clear = button("Clear current scan", false, v -> confirmClear()); add(clear, 18);
        add(text("Scans and OCR are processed on your device. Scanner components may require an initial Google Play services download.", 12, MUTED, false), 12);
        content.setFocusableInTouchMode(true); content.requestFocus(); refreshControls();
    }

    private File pageFile(File dir, int index) { return new File(dir, String.format(Locale.US,"page-%03d.jpg", index+1)); }
    private void restoreScan() {
        String name = prefs.getString("session", null);
        if (name == null || !name.startsWith("scan-")) return;
        File dir = new File(getFilesDir(),name); int count = prefs.getInt("pages",0);
        if (count < 1 || count > 20 || !new File(dir,"document.pdf").isFile()) return;
        for(int i=0;i<count;i++) if(!pageFile(dir,i).isFile()) return;
        session=dir; pageCount=count;
    }
    private void showPage() {
        preview.setImageDrawable(null);
        if(previewBitmap!=null){previewBitmap.recycle(); previewBitmap=null;}
        if(pageCount>0 && session!=null) {
            previewBitmap=decodeSampled(pageFile(session,page), 1400); preview.setImageBitmap(previewBitmap);
            empty.setVisibility(previewBitmap==null?View.VISIBLE:View.GONE);
            empty.setText("Preview unavailable"); pageLabel.setText("Page " + (page+1) + " of " + pageCount);
        } else { empty.setText("No document yet\nTap Scan to get started"); empty.setVisibility(View.VISIBLE); pageLabel.setText("No pages"); }
        refreshControls();
    }
    private static Bitmap decodeSampled(File file,int max) {
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getAbsolutePath(),o);
        int sample=1;while(Math.max(o.outWidth,o.outHeight)/sample>max*2)sample*=2;
        o.inJustDecodeBounds=false;o.inSampleSize=sample;return BitmapFactory.decodeFile(file.getAbsolutePath(),o);
    }
    private void refreshControls() {
        if(scanButton==null||clear==null)return;
        boolean has=pageCount>0 && !busy;
        scanButton.setEnabled(!busy); prev.setEnabled(has&&page>0); next.setEnabled(has&&page+1<pageCount);
        jpeg.setEnabled(has);png.setEnabled(has);pdf.setEnabled(has);recognize.setEnabled(has);clear.setEnabled(has);
        boolean textReady=has && ocrText.length()>0;copy.setEnabled(textReady);txt.setEnabled(textReady);ocrText.setEnabled(!busy);
    }
    private void setBusy(boolean state,String msg) {busy=state;status.setText(msg);progress.setVisibility(state?View.VISIBLE:View.GONE);refreshControls();}
    private void toast(String msg) { Toast.makeText(this,msg,Toast.LENGTH_LONG).show(); }
    private void fail(String label,Throwable e) {
        String detail=e.getMessage(); if(detail==null||detail.isEmpty())detail=e.getClass().getSimpleName();
        setBusy(false,label);new AlertDialog.Builder(this).setTitle(label).setMessage(detail).setPositiveButton("OK",null).show();
    }
    private void startScan() {
        if(busy)return;
        if(pageCount>0) {new AlertDialog.Builder(this).setTitle("Start a new scan?").setMessage("A successful new scan replaces the current document. Export it first if you want to keep it.").setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,w)->launchScanner()).show();}
        else launchScanner();
    }
    private void launchScanner() {
        setBusy(true,"Opening scanner…");
        GmsDocumentScannerOptions options = new GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true).setPageLimit(20)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build();
        GmsDocumentScanning.getClient(options).getStartScanIntent(this)
            .addOnSuccessListener(this, sender -> {try{startIntentSenderForResult(sender,SCAN,null,0,0,0);}catch(Exception e){fail("Cannot open scanner",e);}})
            .addOnFailureListener(this,e->fail("Scanner unavailable",e));
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==SCAN) {
            if(result!=RESULT_OK || data==null) {setBusy(false,"Scan cancelled");return;}
            GmsDocumentScanningResult scan=GmsDocumentScanningResult.fromActivityResultIntent(data);
            if(scan==null||scan.getPages()==null||scan.getPages().isEmpty()||scan.getPdf()==null){setBusy(false,"No scan returned");return;}
            List<Uri> images=new ArrayList<>();for(GmsDocumentScanningResult.Page p:scan.getPages())images.add(p.getImageUri());
            storeScan(images,scan.getPdf().getUri());
        } else if(request==SAVE) {
            String kind=pendingKind; int index=pendingPage; String name=pendingSession; String text=pendingText;
            pendingKind=null;pendingSession=null;pendingText=null;
            if(result!=RESULT_OK||data==null||data.getData()==null){setBusy(false,"Export cancelled");return;}
            if(kind==null||name==null||!name.startsWith("scan-")){setBusy(false,"Export expired; try again");return;}
            writeExport(data.getData(),kind,new File(getFilesDir(),name),index,text);
        }
    }
    private void storeScan(List<Uri> images,Uri pdfUri) {
        setBusy(true,"Saving scanned pages…"); File old=session;
        worker.execute(()->{
            File dir=new File(getFilesDir(),"scan-"+UUID.randomUUID());
            try {
                if(!dir.mkdir())throw new IOException("Cannot create scan folder");
                for(int i=0;i<images.size();i++)copyUri(images.get(i),pageFile(dir,i));
                copyUri(pdfUri,new File(dir,"document.pdf"));
                if(!prefs.edit().putString("session",dir.getName()).putInt("pages",images.size()).commit())throw new IOException("Cannot save scan index");
                if(old!=null)deleteTree(old);
                runOnUiThread(()->{session=dir;pageCount=images.size();page=0;ocrText.setText("");showPage();setBusy(false,"Scan ready · "+pageCount+" page(s)");});
            } catch(Exception e){deleteTree(dir);runOnUiThread(()->fail("Cannot save scan",e));}
        });
    }
    private static void transfer(InputStream in,OutputStream out)throws IOException {byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
    private void copyUri(Uri uri,File dest)throws IOException {
        try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(dest)) {
            if(in==null)throw new IOException("Cannot open scan data"); transfer(in,out);
        }
        if(dest.length()==0)throw new IOException("Empty scan data");
    }
    private void requestSave(String kind) {
        if(busy||session==null)return;
        pendingKind=kind;pendingPage=page;pendingSession=session.getName();pendingText="txt".equals(kind)?ocrText.getText().toString():null;
        String mime, ext; switch(kind){case "jpeg":mime="image/jpeg";ext="jpg";break;case "png":mime="image/png";ext="png";break;case "pdf":mime="application/pdf";ext="pdf";break;default:mime="text/plain";ext="txt";}
        String stamp=new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date());
        String suffix=(kind.equals("jpeg")||kind.equals("png"))?String.format(Locale.US,"-p%02d",page+1):"";
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType(mime);intent.putExtra(Intent.EXTRA_TITLE,"PaperScan-"+stamp+suffix+"."+ext);
        setBusy(true,"Choose where to save…");
        try{startActivityForResult(intent,SAVE);}catch(Exception e){pendingKind=null;pendingSession=null;pendingText=null;fail("Cannot open file picker",e);}
    }
    private void writeExport(Uri target,String kind,File dir,int index,String text) {
        setBusy(true,"Exporting "+kind.toUpperCase(Locale.US)+"…");
        worker.execute(()->{
            try(OutputStream out=getContentResolver().openOutputStream(target,"w")){
                if(out==null)throw new IOException("Cannot open destination");
                switch(kind){
                    case "png":
                        Bitmap bitmap=BitmapFactory.decodeFile(pageFile(dir,index).getAbsolutePath());
                        if(bitmap==null)throw new IOException("Cannot decode page");
                        try{if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG encoding failed");}finally{bitmap.recycle();}
                        break;
                    case "txt":out.write((text==null?"":text).getBytes(StandardCharsets.UTF_8));break;
                    case "jpeg":case "pdf":
                        File file=kind.equals("pdf")?new File(dir,"document.pdf"):pageFile(dir,index);
                        try(InputStream in=new FileInputStream(file)){transfer(in,out);}break;
                    default:throw new IOException("Unknown export format");
                }
                out.flush();
            }catch(Exception|OutOfMemoryError e){runOnUiThread(()->fail("Export failed (destination may be incomplete)",e));return;}
            runOnUiThread(()->{setBusy(false,"Export saved");toast("File saved successfully");});
        });
    }
    private void runOcr() {
        if(busy||session==null)return;
        if(ocrText.length()>0){new AlertDialog.Builder(this).setTitle("Replace existing text?").setMessage("Running OCR again replaces the text currently shown.").setNegativeButton("Cancel",null).setPositiveButton("Recognize",(d,w)->performOcr()).show();}
        else performOcr();
    }
    private void performOcr() {
        File dir=session;int count=pageCount;setBusy(true,"Recognizing English text…");
        worker.execute(()->{
            TextRecognizer recognizer=null;
            try{
                recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                StringBuilder combined=new StringBuilder();
                boolean foundText=false;
                for(int i=0;i<count;i++){
                    final int number=i+1;runOnUiThread(()->status.setText("Reading page "+number+" of "+count+"…"));
                    Bitmap image=decodeSampled(pageFile(dir,i),2000);
                    if(image==null)throw new IOException("Cannot read page "+number);
                    try{
                        String recognized=Tasks.await(recognizer.process(InputImage.fromBitmap(image,0))).getText();
                        if(!recognized.trim().isEmpty())foundText=true;
                        if(count>1)combined.append("--- Page ").append(number).append(" ---\n");
                        combined.append(recognized);
                        if(i+1<count)combined.append("\n\n");
                    }finally{image.recycle();}
                }
                String value=foundText?combined.toString():"";
                try(OutputStream out=new FileOutputStream(new File(dir,"ocr.txt"))){out.write(value.getBytes(StandardCharsets.UTF_8));}
                runOnUiThread(()->{ocrText.setText(value);setBusy(false,value.trim().isEmpty()?"No text recognized":"OCR complete · review for accuracy");});
            }catch(Exception|OutOfMemoryError e){runOnUiThread(()->fail("OCR failed",e));}
            finally{if(recognizer!=null)recognizer.close();}
        });
    }
    private void loadSavedText() {
        File file=new File(session,"ocr.txt");if(!file.isFile())return;
        try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){transfer(in,out);ocrText.setText(new String(out.toByteArray(),StandardCharsets.UTF_8));}catch(IOException ignored){}
    }
    private void confirmClear(){new AlertDialog.Builder(this).setTitle("Clear scan?").setMessage("This removes the local working copy and OCR text. Previously exported files are not affected.").setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->{
        File old=session;if(!prefs.edit().remove("session").remove("pages").commit()){toast("Cannot clear scan index");return;}
        session=null;pageCount=0;page=0;ocrText.setText("");showPage();setBusy(false,"Current scan cleared");if(old!=null)worker.execute(()->deleteTree(old));
    }).show();}
    private static void deleteTree(File f){File[] children=f.listFiles();if(children!=null)for(File child:children)deleteTree(child);f.delete();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("page",page);out.putString("pendingKind",pendingKind);out.putInt("pendingPage",pendingPage);out.putString("pendingSession",pendingSession);out.putString("pendingText",pendingText);}
    @Override protected void onDestroy(){worker.shutdown();super.onDestroy();}
}
