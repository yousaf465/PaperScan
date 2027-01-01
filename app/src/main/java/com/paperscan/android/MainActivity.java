package com.paperscan.android;

import android.app.Activity;
import android.provider.DocumentsContract;
import androidx.core.content.FileProvider;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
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
    private String installedVersionSuffix() {
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return version == null || version.isEmpty() ? "" : " v" + version;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private static final int SCAN = 100, SAVE = 101;
    private static final int BG = 0xfff6f6f0, INK = 0xff192e4c, MUTED = 0xff52625f, GREEN = 0xff126758, CARD = 0xfffffefa, LINE = 0xffdce0d8, SOFT = 0xffe8f2ec;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private File session;
    private int pageCount, page;
    private boolean busy;
    private Spinner languagePicker;
    private volatile String ocrLanguage="eng";
    private String pendingKind, pendingText;
    private int pendingPage;
    private String pendingSession;
    private Bitmap previewBitmap;
    private TextView status, pageLabel, empty, subtitle;
    private ImageView preview;
    private EditText ocrText;
    private static final int APPEND=102;
    private String appendTarget;
    private Button folderImport, merge, addPages, enhance, scanButton, prev, next, deletePage, jpeg, png, pdf, recognize, copy, txt, clear, gallery, rename, share;
    private TextView documentTitle;
    private boolean textDirty, loadingText;
    private ProgressBar progress;
    private LinearLayout content;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("scanner", MODE_PRIVATE);
        PageDeletion.recover(getFilesDir());
        restoreScan();
        if (state != null) {
            page = Math.max(0, Math.min(state.getInt("page"), pageCount - 1));
            preparedPath=state.getString("preparedPath");
            appendTarget=state.getString("appendTarget");
            pendingKind = state.getString("pendingKind");
            pendingPage = state.getInt("pendingPage");
            pendingSession = state.getString("pendingSession");
            pendingText = state.getString("pendingText");
        }
        buildUi();
        if (session != null) loadSavedText();
        showPage();
        status.setText(pageCount == 0 ? "Ready to scan" : "Last scan restored");
        if(state==null)receivePages(getIntent());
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
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD); b.setMinHeight(dp(48)); b.setPadding(dp(8), dp(8), dp(8), dp(8));
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{0xff81918b, primary ? Color.WHITE : INK}));
        b.setBackground(rounded(primary ? GREEN : CARD, 9, primary ? GREEN : LINE));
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
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        LinearLayout mast=new LinearLayout(this);mast.setGravity(Gravity.CENTER_VERTICAL);mast.setBackgroundColor(INK);mast.setPadding(dp(19),dp(10),dp(19),dp(10));
        TextView mark=text("▤",26,0xffc9e8d8,false);mark.setGravity(Gravity.CENTER);mark.setBackground(rounded(INK,10,0xff9ab6b3));mast.addView(mark,new LinearLayout.LayoutParams(dp(36),dp(36)));
        LinearLayout brand=new LinearLayout(this);brand.setOrientation(LinearLayout.VERTICAL);brand.setPadding(dp(11),0,0,0);brand.addView(text("PaperScan Stable"+installedVersionSuffix(),16,Color.WHITE,true));brand.addView(text("Document scanner",12,0xffcbd6df,false));mast.addView(brand,new LinearLayout.LayoutParams(0,-2,1));root.addView(mast,new LinearLayout.LayoutParams(-1,dp(65)));
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(BG);
        content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(16), dp(18), dp(24)); scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom)); return insets;
            });
        } else { root.setFitsSystemWindows(true); }
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) root.requestApplyInsets();
        TextView heading=text("Document scanner",33,INK,false);heading.setTypeface(Typeface.SERIF);add(heading,0);
        subtitle = text("Auto crop  ·  Multi-page  ·  English / Urdu OCR", 14, MUTED, false); add(subtitle, 4);
        scanButton = button("+  Scan document", true, v -> startScan());
        gallery=button("Gallery",false,v->openGallery());
        folderImport=button("Import images or PDFs",false,v->new AlertDialog.Builder(this).setTitle("Import scans")
            .setItems(new String[]{"All PDFs from a folder","Choose PDF files","Images from a folder"},(d,i)->pickFolder(i))
            .setNegativeButton("Cancel",null).show());add(folderImport,10);
        documentTitle=text("No document selected",17,INK,true);add(documentTitle,12);
        rename=button("Rename document",false,v->{if(session!=null)renameDocument(session,null);});add(rename,6);
        LinearLayout statusRow = new LinearLayout(this); statusRow.setGravity(Gravity.CENTER_VERTICAL);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall); progress.setVisibility(View.GONE);
        statusRow.addView(progress, new LinearLayout.LayoutParams(dp(22), dp(22)));
        status = text("Ready to scan", 13, MUTED, false); status.setPadding(dp(6),0,0,0);
        statusRow.addView(status, new LinearLayout.LayoutParams(0, -2, 1)); add(statusRow, 8);
        FrameLayout frame = new FrameLayout(this); frame.setBackground(rounded(CARD, 14, LINE));
        preview = new ImageView(this); preview.setScaleType(ImageView.ScaleType.FIT_CENTER); preview.setContentDescription("Scanned document preview");
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(-1,-1); ip.setMargins(dp(12),dp(12),dp(12),dp(12)); frame.addView(preview,ip);
        empty = text("No document yet\nTap Scan to get started", 16, MUTED, false); empty.setGravity(Gravity.CENTER); frame.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, dp(300)); fp.topMargin = dp(12); content.addView(frame,fp);
        pageLabel = text("No pages", 14, INK, true); pageLabel.setGravity(Gravity.CENTER); add(pageLabel, 8);
        prev = button("‹ Previous", false, v -> { if (page > 0) {page--; showPage();} });
        next = button("Next ›", false, v -> { if (page + 1 < pageCount) {page++; showPage();} }); add(row(prev,next),6);
        addPages=button("Add pages",false,v->{
            if(busy||session==null)return;
            if(pageCount>=20){toast("This document has reached the 20-page limit.");return;}
            if(saveEditedText()){
                appendTarget=session.getName();
                launchScanner(APPEND,20-pageCount);
            }
        });add(addPages,6);
        deletePage=button("Delete this page",false,v->confirmDeletePage());add(deletePage,6);
        enhance=button("Enhance document",false,v->showEnhancement());add(enhance,8);
        add(text("Export", 19, INK, true), 18);
        add(text("Compressed PDFs are image-only. Under 1 MB may reduce fine detail.", 13, MUTED, false), 4);
        jpeg = button("JPEG", false, v -> {
            if(pageCount==1)requestSave("jpeg");
            else new AlertDialog.Builder(this).setTitle("JPEG").setItems(new String[]{"Current page","All pages in one long JPEG"},(d,i)->{
                if(i==0)requestSave("jpeg");else combine(Collections.singletonList(session),2,false);
            }).show();
        }); png = button("PNG", false, v -> requestSave("png"));
        pdf = button("PDF", false, v -> new AlertDialog.Builder(this).setTitle("PDF · all pages")
            .setItems(new String[]{"Searchable PDF + OCR","Compressed PDF","PDF under 1 MB"},(d,i)->{
                if(i==0)requestSave("pdf");else combine(Collections.singletonList(session),i-1,false);
            }).show()); add(row(jpeg,png,pdf), 8);
        merge=button("Merge scans · PDF or JPEG",false,v->openGallery(true));add(merge,8);
        share=button("Share scanned files",true,v->chooseShare());add(share,8);
        add(text("Text recognition", 19, INK, true), 20);
        languagePicker=new Spinner(this);
        ArrayAdapter<String> languages=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"English","Urdu (اردو)","English + Urdu"});
        languagePicker.setAdapter(languages);add(languagePicker,8);
        String[] codes={"eng","urd","eng+urd"};
        ocrLanguage=prefs.getString("ocrLanguage","eng");
        languagePicker.setSelection(ocrLanguage.equals("urd")?1:ocrLanguage.equals("eng+urd")?2:0);
        languagePicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){ocrLanguage=codes[pos];prefs.edit().putString("ocrLanguage",ocrLanguage).apply();}
            public void onNothingSelected(AdapterView<?> parent){}
        });
        recognize = button("Recognize text · all pages", true, v -> runOcr()); add(recognize, 8);
        ocrText = new EditText(this); ocrText.setTextSize(15); ocrText.setTextColor(INK); ocrText.setHint("Recognized text appears here. You can edit it before exporting.");
        ocrText.setGravity(Gravity.TOP | Gravity.START); ocrText.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ocrText.setMinLines(5); ocrText.setMaxLines(10); ocrText.setPadding(dp(12),dp(12),dp(12),dp(12)); ocrText.setBackground(rounded(Color.WHITE,8,0xffc9d1ca)); add(ocrText,8);
        ocrText.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) { if (copy != null) refreshControls(); }
            public void afterTextChanged(android.text.Editable e) {if(!loadingText && session!=null)textDirty=true;}
        });
        copy = button("Copy text", false, v -> { ClipboardManager cm = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE); cm.setPrimaryClip(ClipData.newPlainText("Scanned text",ocrText.getText().toString())); toast("Text copied"); });
        txt = button("Save TXT", false, v -> requestSave("txt")); add(row(copy,txt),8);
        clear = button("Delete current document", false, v -> confirmClear()); add(clear, 18);
        add(text("Scans and OCR are processed on your device. Scanner components may require an initial Google Play services download.", 12, MUTED, false), 12);
        LinearLayout dock=new LinearLayout(this);dock.setOrientation(LinearLayout.VERTICAL);dock.setBackgroundColor(CARD);
        View rule=new View(this);rule.setBackgroundColor(LINE);dock.addView(rule,new LinearLayout.LayoutParams(-1,dp(1)));
        LinearLayout actions=new LinearLayout(this);actions.setPadding(dp(14),dp(9),dp(14),dp(9));
        gallery.setBackground(rounded(SOFT,9,0xffcbded1));gallery.setTextColor(GREEN);
        actions.addView(gallery,new LinearLayout.LayoutParams(0,dp(48),1));
        LinearLayout.LayoutParams scanParams=new LinearLayout.LayoutParams(0,dp(48),1.6f);scanParams.leftMargin=dp(9);actions.addView(scanButton,scanParams);
        dock.addView(actions);root.addView(dock,new LinearLayout.LayoutParams(-1,-2));
        content.setFocusableInTouchMode(true); content.requestFocus(); refreshControls();
    }

    private File pageFile(File dir, int index) { return new File(dir, String.format(Locale.US,"page-%03d.jpg", index+1)); }
    private void restoreScan() {
        String name = prefs.getString("session", null);
        if (name == null || !name.startsWith("scan-")) return;
        File dir = new File(getFilesDir(),name); int count = validPageCount(dir);
        if (count < 1 || count > 20 || !new File(dir,"document.pdf").isFile()) return;
        for(int i=0;i<count;i++) if(!pageFile(dir,i).isFile()) return;
        session=dir; pageCount=count;
    }
    private void showPage() {
        documentTitle.setText(session==null?"No document selected":titleFor(session));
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
        scanButton.setEnabled(!busy);gallery.setEnabled(!busy);rename.setEnabled(has); prev.setEnabled(has&&page>0); next.setEnabled(has&&page+1<pageCount);
        folderImport.setEnabled(!busy);
        merge.setEnabled(!busy);
        addPages.setVisibility(pageCount>0?View.VISIBLE:View.GONE);
        addPages.setEnabled(has);
        deletePage.setVisibility(pageCount>1?View.VISIBLE:View.GONE);
        deletePage.setEnabled(has&&pageCount>1);
        enhance.setEnabled(has);jpeg.setEnabled(has);share.setEnabled(has);png.setEnabled(has);pdf.setEnabled(has);recognize.setEnabled(has);clear.setEnabled(has);
        boolean textReady=has && ocrText.length()>0;copy.setEnabled(textReady);txt.setEnabled(textReady);ocrText.setEnabled(!busy);languagePicker.setEnabled(!busy);
    }
    private void setBusy(boolean state,String msg) {busy=state;status.setText(msg);progress.setVisibility(state?View.VISIBLE:View.GONE);refreshControls();}
    private void toast(String msg) { Toast.makeText(this,msg,Toast.LENGTH_LONG).show(); }
    private void fail(String label,Throwable e) {
        String detail=e.getMessage(); if(detail==null||detail.isEmpty())detail=e.getClass().getSimpleName();
        setBusy(false,label);new AlertDialog.Builder(this).setTitle(label).setMessage(detail).setPositiveButton("OK",null).show();
    }
    private void startScan() {
        if(busy)return;
        if(saveEditedText())launchScanner(SCAN,20);
    }
    private void launchScanner(int code,int limit) {
        setBusy(true,"Opening scanner…");
        GmsDocumentScannerOptions options = new GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true).setPageLimit(limit)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build();
        GmsDocumentScanning.getClient(options).getStartScanIntent(this)
            .addOnSuccessListener(this, sender -> {try{startIntentSenderForResult(sender,code,null,0,0,0);}catch(Exception e){fail("Cannot open scanner",e);}})
            .addOnFailureListener(this,e->fail("Scanner unavailable",e));
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==PDF_FILES){
            if(result!=RESULT_OK||data==null){setBusy(false,"Import cancelled");return;}
            List<Uri> files=new ArrayList<>();
            ClipData clip=data.getClipData();
            if(clip!=null){
                for(int i=0;i<clip.getItemCount();i++)files.add(clip.getItemAt(i).getUri());
            }else if(data.getData()!=null)files.add(data.getData());
            if(files.isEmpty())setBusy(false,"No PDFs selected");else importPdfs(files,null);
            return;
        }
        if(request==FOLDER||request==PDF_FOLDER){
            if(result==RESULT_OK&&data!=null&&data.getData()!=null)readFolder(data.getData(),request==PDF_FOLDER);
            else setBusy(false,"Folder import cancelled");
            return;
        }
        if(request==SCAN||request==APPEND) {
            if(result!=RESULT_OK || data==null) {setBusy(false,"Scan cancelled");return;}
            GmsDocumentScanningResult scan=GmsDocumentScanningResult.fromActivityResultIntent(data);
            if(scan==null||scan.getPages()==null||scan.getPages().isEmpty()||scan.getPdf()==null){setBusy(false,"No scan returned");return;}
            List<Uri> images=new ArrayList<>();for(GmsDocumentScanningResult.Page p:scan.getPages())images.add(p.getImageUri());
            if(request==APPEND){
                if(session==null||!session.getName().equals(appendTarget)){setBusy(false,"Original document unavailable");return;}
                appendTarget=null;
                appendScan(images,scan.getPdf().getUri());
            }else storeScan(images,scan.getPdf().getUri());
        } else if(request==SAVE_COMBINED){saveCombined(result==RESULT_OK&&data!=null?data.getData():null);} else if(request==SAVE) {
            String kind=pendingKind; int index=pendingPage; String name=pendingSession; String text=pendingText;
            pendingKind=null;pendingSession=null;pendingText=null;
            if(result!=RESULT_OK||data==null||data.getData()==null){setBusy(false,"Export cancelled");return;}
            if(kind==null||name==null||!name.startsWith("scan-")){setBusy(false,"Export expired; try again");return;}
            writeExport(data.getData(),kind,new File(getFilesDir(),name),index,text);
        }
    }
    private void appendScan(List<Uri> images,Uri pdfUri){
        File original=session;
        int count=pageCount,total=count+images.size();
        String title=titleFor(original);
        setBusy(true,"Adding pages…");
        worker.execute(()->{
            try{
                PDFBoxResourceLoader.init(getApplicationContext());
                PageDeletion.append(original,count,title,images.size(),
                    (i,target)->copyUri(images.get(i),target),(source,target)->{
                        try(InputStream stream=getContentResolver().openInputStream(pdfUri)){
                            if(stream==null)throw new IOException("Cannot open new PDF");
                            try(PDDocument doc=PDDocument.load(source);PDDocument extra=PDDocument.load(stream)){
                                if(doc.getNumberOfPages()!=count||extra.getNumberOfPages()!=images.size())
                                    throw new IOException("PDF page count mismatch");
                                for(int i=0;i<images.size();i++)doc.importPage(extra.getPage(i));
                                doc.save(target);
                            }
                        }
                    });
                prefs.edit().putInt("pages",total).apply();
                runOnUiThread(()->{
                    if(isFinishing()||isDestroyed())return;
                    page=count;pageCount=total;setDocumentText("");loadSavedText();showPage();
                    setBusy(false,"Pages added · Run text recognition for updated TXT");
                });
            }catch(Exception|OutOfMemoryError e){
                runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())fail("Could not add pages",e);});
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void receivePages(Intent intent){
        List<Uri> pages=new ArrayList<>();
        if(Intent.ACTION_SEND.equals(intent.getAction())){
            Uri uri=intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if(uri!=null)pages.add(uri);
        }else if(Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())){
            ArrayList<Uri> list=intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if(list!=null)pages.addAll(list);
        }else return;
        if("application/pdf".equals(intent.getType())&&!pages.isEmpty()){
            for(Uri uri:pages)if(uri==null||!"content".equals(uri.getScheme())||
                (getPackageName()+".files").equals(uri.getAuthority()))return;
            new AlertDialog.Builder(this).setTitle("Import "+pages.size()+" PDF(s) as scanned pages?")
                .setPositiveButton("Import",(d,i)->importPdfs(pages,null))
                .setNegativeButton("Cancel",null).show();
            return;
        }
        if(pages.isEmpty()||pages.size()>20){toast("Share 1 to 20 JPEG pages at a time");return;}
        for(Uri uri:pages)if(uri==null||!"content".equals(uri.getScheme())||
            (getPackageName()+".files").equals(uri.getAuthority())){toast("Invalid image source");return;}
        new AlertDialog.Builder(this).setTitle("Import "+pages.size()+" page(s)?")
            .setMessage("Save as a new scan in PaperScan Stable. The original stays in the sending app.")
            .setNegativeButton("Cancel",(d,i)->finish())
            .setPositiveButton("Import",(d,i)->storeScan(pages,null)).show();
    }

    private void importPdfs(List<Uri> sources,List<String> names){
        setBusy(true,"Importing PDFs…");
        worker.execute(()->{
            List<File> saved=new ArrayList<>();
            List<String> failures=new ArrayList<>();
            for(int i=0;i<sources.size();i++){
                Uri uri=sources.get(i);
                String title=names==null?"PDF "+(i+1):names.get(i);
                File temp=null;
                int before=saved.size();
                try{
                    if(names==null){
                        try(android.database.Cursor c=getContentResolver().query(uri,
                                new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
                            if(c!=null&&c.moveToFirst()&&!c.isNull(0))title=c.getString(0).replaceFirst("(?i)[.]pdf$","");
                        }
                    }
                    temp=File.createTempFile("import-", ".pdf",getCacheDir());
                    copyUri(uri,temp);
                    renderPdf(temp,title,i+1,sources.size(),saved);
                }catch(Exception|OutOfMemoryError e){
                    while(saved.size()>before)deleteTree(saved.remove(saved.size()-1));
                    failures.add(title+" — "+(e instanceof SecurityException?"Locked or inaccessible":
                        e instanceof OutOfMemoryError?"Insufficient memory":"Could not open or save PDF"));
                }finally{if(temp!=null)temp.delete();}
            }
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                if(!saved.isEmpty())selectDocument(saved.get(0));
                setBusy(false,(sources.size()-failures.size())+" of "+sources.size()+" PDFs imported · "+saved.size()+" scans");
                if(!failures.isEmpty())new AlertDialog.Builder(this).setTitle("Skipped PDFs")
                    .setItems(failures.toArray(new String[0]),null).setPositiveButton("OK",null).show();
            });
        });
    }

    private void renderPdf(File input,String title,int number,int total,List<File> saved)throws IOException{
        try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(input,android.os.ParcelFileDescriptor.MODE_READ_ONLY);
            android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd)){
            int count=renderer.getPageCount();
            if(count<1)throw new IOException("Empty PDF");
            for(int start=0;start<count;start+=20){
                File stage=new File(getFilesDir(),"import-"+UUID.randomUUID());
                File dest=new File(getFilesDir(),"scan-"+UUID.randomUUID());
                if(!stage.mkdir())throw new IOException("Cannot create scan folder");
                try{
                    List<File> pages=new ArrayList<>();
                    for(int i=start;i<Math.min(count,start+20);i++){
                        int current=i+1;
                        runOnUiThread(()->status.setText("PDF "+number+" of "+total+" · page "+current+" of "+count));
                        File image=pageFile(stage,i-start);
                        try(android.graphics.pdf.PdfRenderer.Page p=renderer.openPage(i);
                            FileOutputStream out=new FileOutputStream(image)){
                            int w=p.getWidth(),h=p.getHeight();
                            if(w<1||h<1)throw new IOException("Invalid page");
                            double scale=2400.0/Math.max(w,h);
                            Bitmap bitmap=Bitmap.createBitmap(Math.max(1,(int)Math.round(w*scale)),
                                Math.max(1,(int)Math.round(h*scale)),Bitmap.Config.ARGB_8888);
                            try{
                                bitmap.eraseColor(Color.WHITE);
                                p.render(bitmap,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                                if(!bitmap.compress(Bitmap.CompressFormat.JPEG,94,out))throw new IOException("Cannot save page");
                            }finally{bitmap.recycle();}
                        }
                        pages.add(image);
                    }
                    ScanExport.pdf(getApplicationContext(),pages,new File(stage,"document.pdf"),false);
                    writeTextAtomic(new File(stage,"title.txt"),FolderOrder.partTitle(title,start,count));
                    if(!stage.renameTo(dest))throw new IOException("Cannot publish scan");
                    saved.add(dest);
                }finally{if(stage.exists())deleteTree(stage);}
            }
        }
    }

    private static final int FOLDER=104,PDF_FOLDER=105,PDF_FILES=106;
    private void pickFolder(int mode){
        if(busy||!saveEditedText())return;
        setBusy(true,mode==2?"Choose a folder containing images":"Choose PDFs to import");
        try{
            if(mode==1){
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/pdf").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),PDF_FILES);
                return;
            }
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),mode==0?PDF_FOLDER:FOLDER);}
        catch(Exception e){fail("Cannot open folder picker",e);}
    }

    private void readFolder(Uri tree,boolean pdfOnly){
        setBusy(true,pdfOnly?"Looking for PDFs…":"Looking for scanned images…");
        worker.execute(()->{
            try{
                String id=DocumentsContract.getTreeDocumentId(tree);
                Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
                List<String> names=new ArrayList<>();
                List<Uri> images=new ArrayList<>();
                String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
                try(android.database.Cursor cursor=getContentResolver().query(children,columns,null,null,null)){
                    if(cursor==null)throw new IOException("Cannot read folder");
                    while(cursor.moveToNext()){
                        String name=cursor.getString(1);
                        if(!(pdfOnly?FolderOrder.pdf(name):FolderOrder.accept(name))||DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2)))continue;
                        names.add(name);
                        images.add(DocumentsContract.buildDocumentUriUsingTree(tree,cursor.getString(0)));
                    }
                }
                List<Integer> order=new ArrayList<>();
                for(int i=0;i<names.size();i++)order.add(i);
                Collections.sort(order,(a,b)->FolderOrder.compare(names.get(a),names.get(b)));
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    setBusy(false,order.size()+" files found");
                    if(order.isEmpty()){toast(pdfOnly?"No PDFs here. Choose the folder containing the files.":"No JPEG or PNG images here. Choose the folder containing the files.");return;}
                    String[] labels=new String[order.size()];
                    boolean[] checked=new boolean[labels.length];
                    Arrays.fill(checked,true);
                    for(int i=0;i<labels.length;i++)labels[i]=names.get(order.get(i));
                    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(pdfOnly?"Import PDFs as scanned pages":"Import in filename order")
                        .setMultiChoiceItems(labels,checked,(d,i,on)->checked[i]=on)
                        .setNeutralButton("Clear all",null).setNegativeButton("Cancel",null)
                        .setPositiveButton("Next",null).show();
                    Button toggle=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
                    toggle.setOnClickListener(v->{
                        boolean select="Select all".contentEquals(toggle.getText());
                        Arrays.fill(checked,select);
                        for(int i=0;i<checked.length;i++)dialog.getListView().setItemChecked(i,select);
                        toggle.setText(select?"Clear all":"Select all");
                    });
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                        List<Uri> selected=new ArrayList<>();
                        List<String> titles=new ArrayList<>();
                        for(int i=0;i<checked.length;i++)if(checked[i]){
                            selected.add(images.get(order.get(i)));
                            titles.add(labels[i].substring(0,labels[i].lastIndexOf('.')));
                        }
                        if(selected.isEmpty()){toast("Select at least one file");return;}
                        dialog.dismiss();
                        if(pdfOnly){importPdfs(selected,titles);return;}
                        new AlertDialog.Builder(this).setTitle("Import "+selected.size()+" image(s)")
                            .setItems(new String[]{"Separate documents",selected.size()>20?"Group into scans of 20 pages":"One multi-page scan"},
                                (d,i)->importFolder(selected,titles,i==0?1:20))
                            .setNegativeButton("Cancel",null).show();
                    });
                });
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&!isFinishing())fail("Cannot read folder",e);});}
        });
    }

    private void importFolder(List<Uri> images,List<String> titles,int batch){
        setBusy(true,"Importing images…");
        worker.execute(()->{
            File first=null;
            int imported=0;
            String error=null;
            for(int start=0;start<images.size();start+=batch){
                int end=Math.min(images.size(),start+batch);
                File stage=new File(getFilesDir(),"import-"+UUID.randomUUID());
                File dest=new File(getFilesDir(),"scan-"+UUID.randomUUID());
                try{
                    if(!stage.mkdir())throw new IOException("Cannot create scan folder");
                    List<File> pages=new ArrayList<>();
                    for(int i=start;i<end;i++){
                        int number=i+1;
                        runOnUiThread(()->status.setText("Importing "+number+" of "+images.size()));
                        File file=pageFile(stage,i-start);
                        copyUri(images.get(i),file);
                        BitmapFactory.Options info=new BitmapFactory.Options();
                        info.inJustDecodeBounds=true;
                        BitmapFactory.decodeFile(file.getPath(),info);
                        if("image/png".equals(info.outMimeType)){
                            Bitmap bitmap=decodeSampled(file,2400);
                            if(bitmap==null)throw new IOException("Unreadable PNG");
                            try(FileOutputStream out=new FileOutputStream(file)){
                                if(bitmap.hasAlpha()){
                                    
                                    // Flatten transparent areas on white paper.
                                    Bitmap paper=Bitmap.createBitmap(bitmap.getWidth(),bitmap.getHeight(),Bitmap.Config.ARGB_8888);
                                    try{
                                        android.graphics.Canvas canvas=new android.graphics.Canvas(paper);
                                        canvas.drawColor(Color.WHITE);
                                        canvas.drawBitmap(bitmap,0,0,null);
                                        if(!paper.compress(Bitmap.CompressFormat.JPEG,96,out))throw new IOException("Cannot convert PNG");
                                    }finally{paper.recycle();}
                                }else if(!bitmap.compress(Bitmap.CompressFormat.JPEG,96,out))throw new IOException("Cannot convert PNG");
                            }finally{bitmap.recycle();}
                        }else if(!"image/jpeg".equals(info.outMimeType))throw new IOException("Unsupported or damaged image");
                        pages.add(file);
                    }
                    ScanExport.pdf(getApplicationContext(),pages,new File(stage,"document.pdf"),false);
                    writeTextAtomic(new File(stage,"title.txt"),titles.get(start));
                    if(!stage.renameTo(dest))throw new IOException("Cannot save scan");
                    if(first==null)first=dest;
                    imported+=pages.size();
                }catch(Exception|OutOfMemoryError e){
                    deleteTree(stage);
                    error="Import stopped at "+titles.get(start)+". "+(e instanceof OutOfMemoryError?"Image too large":e.getMessage());
                    break;
                }
            }
            File open=first;
            int done=imported;
            String problem=error;
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                if(open!=null)selectDocument(open);
                setBusy(false,done+" of "+images.size()+" images imported");
                if(problem!=null)toast(problem);
            });
        });
    }

    private void storeScan(List<Uri> images,Uri pdfUri) {
        setBusy(true,"Saving scanned pages…");
        worker.execute(()->{
            File dir=new File(getFilesDir(),"scan-"+UUID.randomUUID());
            try {
                if(!dir.mkdir())throw new IOException("Cannot create scan folder");
                for(int i=0;i<images.size();i++)copyUri(images.get(i),pageFile(dir,i));
                if(pdfUri!=null)copyUri(pdfUri,new File(dir,"document.pdf"));
                else{
                    List<File> files=new ArrayList<>();
                    for(int i=0;i<images.size();i++)files.add(pageFile(dir,i));
                    ScanExport.pdf(getApplicationContext(),files,new File(dir,"document.pdf"),false);
                }
                if(!prefs.edit().putString("session",dir.getName()).putInt("pages",images.size()).commit())throw new IOException("Cannot save scan index");
                // Existing scans remain in the gallery.
                runOnUiThread(()->{session=dir;pageCount=images.size();page=0;setDocumentText("");showPage();setBusy(false,"Scan ready · "+pageCount+" page(s)");});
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
    private static final int SAVE_COMBINED=103;
    private String preparedPath;
    private void selectMerge(List<GalleryEntry> docs){
        if(docs.isEmpty()){toast("No saved scans");return;}
        String[] names=new String[docs.size()];
        for(int i=0;i<names.length;i++)names[i]=docs.get(i).title+" · "+docs.get(i).details;
        List<File> selected=new ArrayList<>();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Select scans in merge order")
            .setMultiChoiceItems(names,null,(d,i,on)->{
                File file=docs.get(i).dir;
                if(on)selected.add(file);else selected.remove(file);
            }).setNegativeButton("Cancel",null).setPositiveButton("Next",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(selected.isEmpty()){toast("Select at least one scan");return;}
            dialog.dismiss();
            new AlertDialog.Builder(this).setTitle("Merge into one file")
                .setItems(new String[]{"Compressed PDF","PDF under 1 MB","Long JPEG"},(d,i)->combine(selected,i,false))
                .setNegativeButton("Cancel",null).show();
        });
    }

    private void combine(List<File> docs,int mode,boolean shareNow){
        if(busy||!saveEditedText())return;
        String base=docs.size()>1?"Merged scans":titleFor(docs.get(0)).replaceAll("[^\\p{L}\\p{N} ._-]","_");
        String filename=base+(mode==2?"-combined.jpg":mode==1?"-under-1MB.pdf":"-compressed.pdf");
        setBusy(true,"Preparing "+filename);
        worker.execute(()->{
            File batch=new File(new File(getCacheDir(),"shared-scans"),UUID.randomUUID().toString());
            File output=new File(batch,filename);
            try{
                if(!batch.mkdirs())throw new IOException("Cannot create export folder");
                List<File> pages=new ArrayList<>();
                for(File dir:docs){
                    int n=validPageCount(dir);
                    if(n==0)throw new IOException("Scan unavailable");
                    for(int i=0;i<n;i++)pages.add(pageFile(dir,i));
                }
                if(mode==2)ScanExport.jpeg(pages,output);
                else ScanExport.pdf(getApplicationContext(),pages,output,mode==1);
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()){deleteTree(batch);return;}
                    setBusy(false,"Export ready");
                    String mime=mode==2?"image/jpeg":"application/pdf";
                    if(shareNow){shareCombined(output,mime);return;}
                    new AlertDialog.Builder(this).setTitle(filename)
                        .setMessage(pages.size()+" pages · "+((output.length()+999)/1000)+" KB"+(mode==2?"":"\nImage-only PDF"))
                        .setPositiveButton("Save",(d,w)->{
                            preparedPath=output.getAbsolutePath();
                            setBusy(true,"Choose where to save…");
                            try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE).setType(mime)
                                .putExtra(Intent.EXTRA_TITLE,filename),SAVE_COMBINED);}
                            catch(Exception e){preparedPath=null;deleteTree(batch);fail("Cannot open file picker",e);}
                        }).setNeutralButton("Share",(d,w)->shareCombined(output,mime))
                        .setNegativeButton("Cancel",(d,w)->deleteTree(batch))
                        .setOnCancelListener(d->deleteTree(batch)).show();
                });
            }catch(Exception|OutOfMemoryError e){
                deleteTree(batch);
                runOnUiThread(()->{if(!isDestroyed()&&!isFinishing())fail("Cannot combine pages",e);});
            }
        });
    }

    private void shareCombined(File output,String mime){
        try{
            Uri uri=FileProvider.getUriForFile(this,getPackageName()+".files",output);
            Intent send=new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newUri(getContentResolver(),output.getName(),uri));
            startActivity(Intent.createChooser(send,"Share file"));
        }catch(Exception e){fail("Cannot share file",e);}
    }

    private void saveCombined(Uri uri){
        if(preparedPath==null){setBusy(false,"Export expired. Try again.");return;}
        File source=new File(preparedPath);
        preparedPath=null;
        if(uri==null){deleteTree(source.getParentFile());setBusy(false,"Export cancelled");return;}
        setBusy(true,"Saving file…");
        worker.execute(()->{
            try(InputStream in=new FileInputStream(source);OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new IOException("Cannot open destination");
                transfer(in,out);
            }catch(Exception e){runOnUiThread(()->fail("Save failed",e));return;}
            finally{deleteTree(source.getParentFile());}
            runOnUiThread(()->setBusy(false,"File saved"));
        });
    }

    private void requestSave(String kind) {
        if(busy||session==null)return;
        if(!saveEditedText())return;
        pendingKind=kind;pendingPage=page;pendingSession=session.getName();pendingText="txt".equals(kind)?ocrText.getText().toString():null;
        String mime, ext; switch(kind){case "jpeg":mime="image/jpeg";ext="jpg";break;case "png":mime="image/png";ext="png";break;case "pdf":mime="application/pdf";ext="pdf";break;default:mime="text/plain";ext="txt";}
        String stamp=titleFor(session).replaceAll("[^\\p{L}\\p{N} ._-]", "_").trim();if(stamp.isEmpty())stamp="PaperScan";
        String suffix=(kind.equals("jpeg")||kind.equals("png"))?String.format(Locale.US,"-p%02d",page+1):"";
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType(mime);intent.putExtra(Intent.EXTRA_TITLE,stamp+suffix+"."+ext);
        setBusy(true,"Choose where to save…");
        try{startActivityForResult(intent,SAVE);}catch(Exception e){pendingKind=null;pendingSession=null;pendingText=null;fail("Cannot open file picker",e);}
    }
    private void writeExport(Uri target,String kind,File dir,int index,String text) {
        setBusy(true,"Exporting "+kind.toUpperCase(Locale.US)+"…");
        worker.execute(()->{
            try {
                File preparedPdf="pdf".equals(kind)?ensureSearchablePdf(dir):null;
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
                        File file=kind.equals("pdf")?preparedPdf:pageFile(dir,index);
                        try(InputStream in=new FileInputStream(file)){transfer(in,out);}break;
                    default:throw new IOException("Unknown export format");
                }
                out.flush();
                }
            }catch(Exception|OutOfMemoryError e){runOnUiThread(()->fail("Export failed (destination may be incomplete)",e));return;}
            runOnUiThread(()->{setBusy(false,"Export saved");toast("File saved successfully");});
        });
    }
    private File ensureSearchablePdf(File dir)throws Exception {
        String lang=ocrLanguage;
        File ready=new File(dir,"searchable-v2-"+lang+".pdf");
        if(!ready.isFile()||ready.length()==0){
            File temp=new File(dir,"searchable-v2-"+lang+".tmp");
            try{
                SearchablePdf.generate(getApplicationContext(),dir,validPageCount(dir),temp,lang,
                    message->runOnUiThread(()->status.setText(message)));
                if(!temp.renameTo(ready))throw new IOException("Cannot save searchable PDF");
            }finally{temp.delete();}
        }
        return ready;
    }
    private void chooseShare(){
        if(busy||session==null||!saveEditedText())return;
        ArrayList<String> options=new ArrayList<>(Arrays.asList("Searchable PDF · all pages","JPEG · current page","PNG · current page"));
        if(pageCount>1){options.add("JPEG · all pages");options.add("PNG · all pages");}
        options.add("Compressed PDF");options.add("PDF under 1 MB");
        if(pageCount>1)options.add("Long JPEG · all pages");
        options.add("Recognized text · TXT");
        new AlertDialog.Builder(this).setTitle("Share "+titleFor(session))
            .setItems(options.toArray(new String[0]),(d,index)->{
                String choice=options.get(index);
                if(choice.startsWith("Compressed"))combine(Collections.singletonList(session),0,true);
                else if(choice.startsWith("PDF under"))combine(Collections.singletonList(session),1,true);
                else if(choice.startsWith("Long JPEG"))combine(Collections.singletonList(session),2,true);
                else if(choice.startsWith("Searchable"))prepareShare("pdf",true);
                else if(choice.startsWith("JPEG"))prepareShare("jpeg",choice.contains("all pages"));
                else if(choice.startsWith("PNG"))prepareShare("png",choice.contains("all pages"));
                else prepareShare("txt",true);
            }).setNegativeButton("Cancel",null).show();
    }
    private void prepareShare(String kind,boolean all){
        if(busy||session==null||!saveEditedText())return;
        File dir=session;int index=page,count=pageCount;
        String title=titleFor(dir);
        String base=title.replaceAll("[^\\p{L}\\p{N} ._-]","_").trim();
        if(base.isEmpty()||base.equals(".")||base.equals(".."))base="PaperScan";
        final String filename=base;
        String edited=ocrText.getText().toString();
        setBusy(true,"Preparing files to share…");
        worker.execute(()->{
            File root=new File(getCacheDir(),"shared-scans");
            File batch=new File(root,UUID.randomUUID().toString());
            try{
                if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Cannot create sharing cache");
                File[] old=root.listFiles();long cutoff=System.currentTimeMillis()-7L*24*60*60*1000;
                if(old!=null)for(File f:old)if(f.lastModified()<cutoff)deleteTree(f);
                if(!batch.mkdir())throw new IOException("Cannot create shared files");
                ArrayList<File> files=new ArrayList<>();
                String mime;
                if("pdf".equals(kind)){
                    mime="application/pdf";File dest=new File(batch,filename+".pdf");
                    copyFile(ensureSearchablePdf(dir),dest);files.add(dest);
                }else if("txt".equals(kind)){
                    mime="text/plain";String value=edited;
                    if(value.trim().isEmpty()){
                        ensureSearchablePdf(dir);value=readText(new File(dir,"pdf-ocr.txt"));
                    }
                    if(value.trim().isEmpty())throw new IOException("No text recognized");
                    File dest=new File(batch,filename+".txt");
                    try(FileOutputStream out=new FileOutputStream(dest)){out.write(value.getBytes(StandardCharsets.UTF_8));}
                    files.add(dest);
                }else{
                    boolean isPng="png".equals(kind);mime=isPng?"image/png":"image/jpeg";
                    int from=all?0:index,to=all?count:index+1;
                    for(int i=from;i<to;i++){
                        final int number=i+1;runOnUiThread(()->status.setText("Preparing page "+number+" of "+count+"…"));
                        File dest=new File(batch,filename+String.format(Locale.US,"-p%02d",i+1)+(isPng?".png":".jpg"));
                        if(isPng){
                            Bitmap bmp=BitmapFactory.decodeFile(pageFile(dir,i).getAbsolutePath());
                            if(bmp==null)throw new IOException("Cannot decode page "+number);
                            try(FileOutputStream out=new FileOutputStream(dest)){
                                if(!bmp.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG encoding failed");
                            }finally{bmp.recycle();}
                        }else copyFile(pageFile(dir,i),dest);
                        files.add(dest);
                    }
                }
                ArrayList<Uri> uris=new ArrayList<>();
                for(File f:files)uris.add(FileProvider.getUriForFile(this,getPackageName()+".files",f));
                runOnUiThread(()->{
                    if(isFinishing()||isDestroyed())return;
                    setBusy(false,"Ready to share "+uris.size()+" file(s)");
                    try{
                        Intent send=new Intent(uris.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE);
                        send.setType(mime);send.putExtra(Intent.EXTRA_SUBJECT,title);
                        if(uris.size()==1)send.putExtra(Intent.EXTRA_STREAM,uris.get(0));
                        else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);
                        ClipData clip=ClipData.newUri(getContentResolver(),title,uris.get(0));
                        for(int i=1;i<uris.size();i++)clip.addItem(new ClipData.Item(uris.get(i)));
                        send.setClipData(clip);send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(send,"Share scanned files"));
                    }catch(Exception e){fail("Cannot open sharing menu",e);}
                });
            }catch(Exception|OutOfMemoryError e){deleteTree(batch);runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())fail("Sharing failed",e);});}
        });
    }
    private static void copyFile(File source,File dest)throws IOException{
        try(InputStream in=new FileInputStream(source);OutputStream out=new FileOutputStream(dest)){transfer(in,out);}
    }
    private void showEnhancement(){
        if(busy||session==null)return;
        Bitmap source=decodeSampled(pageFile(session,page),500);
        if(source==null){toast("Cannot preview page");return;}
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(8),dp(12),dp(8));
        float[] detected=DocumentGeometry.detect(source);
        CropEditorView crop=new CropEditorView(this,source,detected);panel.addView(crop,new LinearLayout.LayoutParams(-1,dp(270)));
        TextView hint=text(DocumentGeometry.isFull(detected)?"No reliable paper border found. Drag corners to crop.":"Paper border detected. Drag corners to refine.",12,MUTED,false);panel.addView(hint);
        Button auto=button("Auto crop",false,v->{float[] q=DocumentGeometry.detect(source);crop.selection(q);hint.setText(DocumentGeometry.isFull(q)?"No reliable border found; full page retained.":"Border detected. Adjust corners if needed.");});
        Button reset=button("Reset crop",false,v->{crop.selection(DocumentGeometry.full());hint.setText("Full page selected");});panel.addView(row(auto,reset));
        Spinner modes=new Spinner(this);String[] labels={"Automatic document enhancement","Grayscale","Black and white","High contrast","Original color (crop only)"};
        modes.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));panel.addView(modes);
        CheckBox deskew=new CheckBox(this);deskew.setText("Auto deskew (horizontal and vertical alignment)");deskew.setChecked(true);panel.addView(deskew);
        CheckBox all=new CheckBox(this);all.setText("Apply to all pages (auto crop other pages)");all.setChecked(false);panel.addView(all);
        panel.addView(button("Preview corrected page",false,v->{
            Bitmap corrected=null;
            try{
                corrected=correctedBitmap(source,crop.selection(),deskew.isChecked(),modes.getSelectedItemPosition());
                final Bitmap result=corrected;ImageView previewImage=new ImageView(this);previewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);previewImage.setImageBitmap(result);
                AlertDialog previewDialog=new AlertDialog.Builder(this).setTitle("Corrected page preview").setView(previewImage).setPositiveButton("Back to editor",null).create();
                previewDialog.setOnDismissListener(d->{previewImage.setImageDrawable(null);if(result!=source)result.recycle();});previewDialog.show();
            }catch(Exception|OutOfMemoryError e){if(corrected!=null&&corrected!=source)corrected.recycle();toast("Cannot preview correction");}
        }));
        panel.addView(text("Manual corners apply to this page. Other pages use automatic detection. A separate copy preserves originals.",12,MUTED,false));
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Document enhancement").setView(scroll)
            .setNegativeButton("Cancel",null).setPositiveButton("Save enhanced copy",(d,w)->enhanceCopy(modes.getSelectedItemPosition(),all.isChecked(),crop.selection(),deskew.isChecked())).create();
        dialog.setOnDismissListener(d->source.recycle());dialog.show();
    }
    private static Bitmap correctedBitmap(Bitmap source,float[] q,boolean straighten,int mode){
        Bitmap cropped=source,rotated=source,output=null;
        try{
            cropped=DocumentGeometry.crop(source,q);rotated=straighten?DocumentGeometry.deskew(cropped):cropped;
            output=mode==4?rotated:enhancedBitmap(rotated,mode);return output;
        }finally{
            if(cropped!=source&&cropped!=output&&cropped!=rotated)cropped.recycle();
            if(rotated!=source&&rotated!=output)rotated.recycle();
        }
    }
    private static Bitmap enhancedBitmap(Bitmap source,int mode){
        int w=source.getWidth(),h=source.getHeight();Bitmap result=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        int[] row=new int[w];int[] histogram=new int[256];int low=0,high=255,threshold=160;
        if(mode==0||mode==2){
            int step=Math.max(1,Math.max(w,h)/600),total=0;
            for(int y=0;y<h;y+=step){source.getPixels(row,0,w,0,y,w,1);for(int x=0;x<w;x+=step){int p=row[x];int g=(77*Color.red(p)+150*Color.green(p)+29*Color.blue(p))>>8;histogram[g]++;total++;}}
            int sum=0;while(low<254&&sum+histogram[low]<total*0.02){sum+=histogram[low++];}
            sum=0;while(high>low+1&&sum+histogram[high]<total*0.02){sum+=histogram[high--];}
            if(high-low<30){low=0;high=255;}
            if(mode==2){long weighted=0;for(int i=0;i<256;i++)weighted+=(long)i*histogram[i];long partial=0;int n=0;double best=-1;
                for(int i=0;i<255;i++){n+=histogram[i];partial+=(long)i*histogram[i];if(n==0||n==total)continue;double delta=(double)partial/n-(double)(weighted-partial)/(total-n);double score=(double)n*(total-n)*delta*delta;if(score>best){best=score;threshold=i;}}}
        }
        for(int y=0;y<h;y++){source.getPixels(row,0,w,0,y,w,1);for(int x=0;x<w;x++){
            int p=row[x],r=Color.red(p),g=Color.green(p),b=Color.blue(p),gray=(77*r+150*g+29*b)>>8;
            if(mode==1){r=g=b=gray;}else if(mode==2){r=g=b=gray<=threshold?0:255;}
            else if(mode==0){r=clamp((r-low)*255/(high-low));g=clamp((g-low)*255/(high-low));b=clamp((b-low)*255/(high-low));}
            else{r=clamp((int)((r-128)*1.5+128));g=clamp((int)((g-128)*1.5+128));b=clamp((int)((b-128)*1.5+128));}
            row[x]=Color.rgb(r,g,b);
        }result.setPixels(row,0,w,0,y,w,1);}return result;
    }
    private static int clamp(int n){return Math.max(0,Math.min(255,n));}
    private void enhanceCopy(int mode,boolean all,float[] selection,boolean straighten){
        if(busy||session==null||!saveEditedText())return;
        File original=session;int count=pageCount,selected=page;String title=titleFor(original);
        setBusy(true,"Enhancing document…");
        worker.execute(()->{
            File staging=new File(getFilesDir(),"enhance-"+UUID.randomUUID()),dest=new File(getFilesDir(),"scan-"+UUID.randomUUID());
            try{
                if(!staging.mkdir())throw new IOException("Cannot create enhanced copy");
                android.graphics.pdf.PdfDocument doc=new android.graphics.pdf.PdfDocument();
                try{
                    for(int i=0;i<count;i++){
                        File output=pageFile(staging,i);Bitmap input=null,filtered=null;
                        try{
                            if(all||i==selected){
                                input=BitmapFactory.decodeFile(pageFile(original,i).getAbsolutePath());
                                if(input==null)throw new IOException("Cannot read page "+(i+1));
                                filtered=correctedBitmap(input,i==selected?selection:DocumentGeometry.detect(input),straighten,mode);
                                try(FileOutputStream out=new FileOutputStream(output)){if(!filtered.compress(Bitmap.CompressFormat.JPEG,96,out))throw new IOException("Cannot encode page");}
                            }else copyFile(pageFile(original,i),output);
                        }finally{if(filtered!=null&&filtered!=input)filtered.recycle();if(input!=null)input.recycle();}
                        Bitmap bitmap=decodeSampled(output,1800);
                        if(bitmap==null)throw new IOException("Cannot create PDF page");
                        try{
                            int width=bitmap.getWidth()>=bitmap.getHeight()?842:595,height=width==842?595:842;
                            float scale=Math.min((float)width/bitmap.getWidth(),(float)height/bitmap.getHeight());
                            float bw=bitmap.getWidth()*scale,bh=bitmap.getHeight()*scale;
                            android.graphics.pdf.PdfDocument.Page p=doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(width,height,i+1).create());
                            p.getCanvas().drawColor(Color.WHITE);
                            p.getCanvas().drawBitmap(bitmap,null,new android.graphics.RectF((width-bw)/2,(height-bh)/2,(width+bw)/2,(height+bh)/2),new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                            doc.finishPage(p);
                        }finally{bitmap.recycle();}
                    }
                    try(FileOutputStream out=new FileOutputStream(new File(staging,"document.pdf"))){doc.writeTo(out);}
                }finally{doc.close();}
                writeTextAtomic(new File(staging,"title.txt"),title+" (enhanced)");
                if(!staging.renameTo(dest))throw new IOException("Cannot publish enhanced copy");
                runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){if(selectDocument(dest))setBusy(false,"Enhanced copy saved · OCR can be rerun");else setBusy(false,"Enhanced copy saved in gallery");}});
            }catch(Exception|OutOfMemoryError e){deleteTree(staging);runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())fail("Enhancement failed",e);});}
        });
    }
    private void runOcr() {
        if(busy||session==null)return;
        if(ocrText.length()>0){new AlertDialog.Builder(this).setTitle("Replace existing text?").setMessage("Running OCR again replaces the text currently shown.").setNegativeButton("Cancel",null).setPositiveButton("Recognize",(d,w)->performOcr()).show();}
        else performOcr();
    }
    private void performOcr() {
        File dir=session;int count=pageCount;String lang=ocrLanguage;setBusy(true,"Recognizing text…");
        worker.execute(()->{
            OcrEngine recognizer=null;
            try{
                recognizer=new OcrEngine(getApplicationContext(),lang);
                StringBuilder combined=new StringBuilder();
                boolean foundText=false;
                for(int i=0;i<count;i++){
                    final int number=i+1;runOnUiThread(()->status.setText("Reading page "+number+" of "+count+"…"));
                    Bitmap image=decodeSampled(pageFile(dir,i),2000);
                    if(image==null)throw new IOException("Cannot read page "+number);
                    try{
                        String recognized=recognizer.read(image).text;
                        if(!recognized.trim().isEmpty())foundText=true;
                        if(count>1)combined.append("--- Page ").append(number).append(" ---\n");
                        combined.append(recognized);
                        if(i+1<count)combined.append("\n\n");
                    }finally{image.recycle();}
                }
                String value=foundText?combined.toString():"";
                try(OutputStream out=new FileOutputStream(new File(dir,"ocr.txt"))){out.write(value.getBytes(StandardCharsets.UTF_8));}
                runOnUiThread(()->{setDocumentText(value);setBusy(false,value.trim().isEmpty()?"No text recognized":"OCR complete · review for accuracy");});
            }catch(Exception|OutOfMemoryError e){runOnUiThread(()->fail("OCR failed",e));}
            finally{if(recognizer!=null)recognizer.close();}
        });
    }
    private void loadSavedText() {
        File file=new File(session,"ocr.txt");if(!file.isFile())file=new File(session,"pdf-ocr.txt");if(!file.isFile())return;
        try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){transfer(in,out);setDocumentText(new String(out.toByteArray(),StandardCharsets.UTF_8));}catch(IOException ignored){}
    }
    private void confirmDeletePage(){
        if(busy||session==null||pageCount<=1)return;
        final File original=session;
        final int selected=page,count=pageCount;
        new AlertDialog.Builder(this).setTitle("Delete page "+(selected+1)+" of "+count+"?")
            .setMessage("Only this page will be removed. The remaining pages will stay in the same document. Saved OCR text, including edits, will be cleared and can be recognized again. Previously exported files are unaffected.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Delete page",(d,w)->{
                if(busy||!original.equals(session)||pageCount!=count||page!=selected||!saveEditedText())return;
                final String title=titleFor(original);
                setBusy(true,"Deleting page…");
                worker.execute(()->{
                    try{
                        PDFBoxResourceLoader.init(getApplicationContext());
                        PageDeletion.remove(original,count,selected,title,(source,target)->{
                            try(PDDocument pdf=PDDocument.load(source)){
                                if(pdf.getNumberOfPages()!=count)throw new IOException("PDF page count does not match the scan");
                                pdf.removePage(selected);
                                pdf.save(target);
                            }
                        });
                        prefs.edit().putInt("pages",count-1).apply();
                        runOnUiThread(()->{
                            if(isFinishing()||isDestroyed())return;
                            pageCount=count-1;page=Math.min(selected,pageCount-1);
                            setDocumentText("");showPage();
                            setBusy(false,"Page deleted · "+pageCount+" remaining");
                        });
                    }catch(Exception|OutOfMemoryError e){
                        runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())fail("Could not delete page",e);});
                    }
                });
            }).show();
    }
    private void confirmClear(){new AlertDialog.Builder(this).setTitle("Delete document?").setMessage("This permanently removes this document from the gallery. Previously exported files are not affected.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
        File old=session;if(!prefs.edit().remove("session").remove("pages").commit()){toast("Cannot clear scan index");return;}
        session=null;pageCount=0;page=0;setDocumentText("");showPage();setBusy(true,"Deleting document…");worker.execute(()->{if(old!=null)deleteTree(old);runOnUiThread(()->setBusy(false,old!=null&&old.exists()?"Could not fully delete document":"Document deleted"));});
    }).show();}
    private void setDocumentText(String value){loadingText=true;ocrText.setText(value);loadingText=false;textDirty=false;}
    private boolean saveEditedText(){
        if(session==null||!textDirty)return true;
        try{writeTextAtomic(new File(session,"ocr.txt"),ocrText.getText().toString());textDirty=false;return true;}
        catch(IOException e){toast("Cannot save text: "+e.getMessage());return false;}
    }
    private static void writeTextAtomic(File file,String value)throws IOException{
        File temp=new File(file.getParentFile(),file.getName()+".tmp");
        try{try(FileOutputStream out=new FileOutputStream(temp)){out.write(value.getBytes(StandardCharsets.UTF_8));}
            if(!temp.renameTo(file))throw new IOException("Cannot save "+file.getName());
        }finally{temp.delete();}
    }
    private static String readText(File f){
        if(!f.isFile())return "";
        try(InputStream in=new FileInputStream(f);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            transfer(in,out);return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }catch(IOException e){return "";}
    }
    private int validPageCount(File dir){
        File pdfFile=new File(dir,"document.pdf");
        if(!dir.isDirectory()||!pdfFile.isFile()||pdfFile.length()==0)return 0;
        int n=0;while(n<20&&pageFile(dir,n).isFile()&&pageFile(dir,n).length()>0)n++;return n;
    }
    private String titleFor(File dir){
        String name=readText(new File(dir,"title.txt")).trim();
        return name.isEmpty()?"Scan "+new SimpleDateFormat("yyyy-MM-dd HH-mm-ss",Locale.US).format(new Date(new File(dir,"document.pdf").lastModified())):name;
    }
    private static class GalleryEntry{File dir;String title,details,searchable;}
    private void openGallery(){openGallery(false);}
    private void openGallery(boolean merging){
        if(busy||!saveEditedText())return;
        setBusy(true,"Loading gallery…");
        worker.execute(()->{
            List<GalleryEntry> docs=new ArrayList<>();
            File[] dirs=getFilesDir().listFiles((f,name)->name.startsWith("scan-"));
            if(dirs!=null)for(File dir:dirs){
                int n=validPageCount(dir);if(n==0)continue;
                GalleryEntry e=new GalleryEntry();e.dir=dir;e.title=titleFor(dir);
                e.details=n+" page"+(n==1?"":"s")+" · "+new SimpleDateFormat("dd MMM yyyy, HH:mm",Locale.getDefault()).format(new Date(new File(dir,"document.pdf").lastModified()));
                e.searchable=(e.title+" "+readText(new File(dir,"ocr.txt"))+" "+readText(new File(dir,"pdf-ocr.txt"))).toLowerCase(Locale.ROOT);docs.add(e);
            }
            Collections.sort(docs,(a,b)->Long.compare(new File(b.dir,"document.pdf").lastModified(),new File(a.dir,"document.pdf").lastModified()));
            runOnUiThread(()->{setBusy(false,docs.size()+" saved document(s)");if(!isFinishing()&&!isDestroyed()){if(merging)selectMerge(docs);else showGallery(docs);}});
        });
    }
    private void showGallery(List<GalleryEntry> docs){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(8),dp(16),dp(8));
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Search titles or OCR text");panel.addView(search);
        TextView hint=text(docs.isEmpty()?"No documents yet.":"Tap to open. Long press to share, rename or delete.",12,MUTED,false);panel.addView(hint);
        ListView list=new ListView(this);panel.addView(list,new LinearLayout.LayoutParams(-1,dp(350)));
        List<GalleryEntry> visible=new ArrayList<>(docs);
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return visible.size();}
            public Object getItem(int position){return visible.get(position);}
            public long getItemId(int position){return position;}
            public View getView(int position,View convertView,android.view.ViewGroup parent){
                GalleryEntry entry=visible.get(position);
                LinearLayout r=new LinearLayout(MainActivity.this);r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(dp(4),dp(8),dp(4),dp(8));
                ImageView image=new ImageView(MainActivity.this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setImageBitmap(decodeSampled(pageFile(entry.dir,0),100));image.setContentDescription("First page thumbnail");
                r.addView(image,new LinearLayout.LayoutParams(dp(60),dp(78)));
                LinearLayout labels=new LinearLayout(MainActivity.this);labels.setOrientation(LinearLayout.VERTICAL);labels.setPadding(dp(12),0,0,0);
                TextView label=text(entry.title,16,INK,true);label.setMaxLines(2);labels.addView(label);labels.addView(text(entry.details,12,MUTED,false));r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));return r;
            }
        };
        list.setAdapter(adapter);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Document gallery ("+docs.size()+")").setView(panel).setNegativeButton("Close",null).create();
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                String query=s.toString().trim().toLowerCase(Locale.ROOT);visible.clear();
                for(GalleryEntry e:docs)if(e.searchable.contains(query))visible.add(e);
                adapter.notifyDataSetChanged();hint.setText(visible.isEmpty()?"No matching documents":"Tap to open. Long press to share, rename or delete.");
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        list.setOnItemClickListener((p,v,pos,id)->{if(selectDocument(visible.get(pos).dir))dialog.dismiss();});
        list.setOnItemLongClickListener((p,v,pos,id)->{
            File dir=visible.get(pos).dir;dialog.dismiss();
            new AlertDialog.Builder(this).setTitle(titleFor(dir)).setItems(new String[]{"Share","Rename","Delete"},(d,which)->{
                if(which==0){if(selectDocument(dir))chooseShare();}
                else if(which==1)renameDocument(dir,this::openGallery);else deleteGalleryDocument(dir);
            }).setNegativeButton("Cancel",null).show();return true;
        });
        dialog.show();if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private boolean selectDocument(File dir){
        if(!saveEditedText())return false;int n=validPageCount(dir);
        if(n==0){toast("Document missing or incomplete");return false;}
        if(!prefs.edit().putString("session",dir.getName()).putInt("pages",n).commit()){toast("Cannot open document");return false;}
        session=dir;pageCount=n;page=0;setDocumentText("");loadSavedText();showPage();setBusy(false,"Opened "+titleFor(dir));return true;
    }
    private void renameDocument(File dir,Runnable after){
        EditText field=new EditText(this);field.setSingleLine(true);field.setText(titleFor(dir));field.setSelectAllOnFocus(true);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Rename document").setView(field).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=field.getText().toString().trim();if(value.isEmpty()){field.setError("Enter a title");return;}
            try{writeTextAtomic(new File(dir,"title.txt"),value);if(dir.equals(session))documentTitle.setText(value);dialog.dismiss();if(after!=null)after.run();}
            catch(IOException e){toast("Rename failed: "+e.getMessage());}
        });
    }
    private void deleteGalleryDocument(File dir){
        if(dir.equals(session)){confirmClear();return;}
        new AlertDialog.Builder(this).setTitle("Delete "+titleFor(dir)+"?").setMessage("The saved scan will be permanently removed. Exported files are unaffected.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
            setBusy(true,"Deleting document…");worker.execute(()->{deleteTree(dir);runOnUiThread(()->{setBusy(false,dir.exists()?"Could not fully delete document":"Document deleted");openGallery();});});
        }).show();
    }
    @Override protected void onPause(){if(!busy)saveEditedText();super.onPause();}
    private static void deleteTree(File f){File[] children=f.listFiles();if(children!=null)for(File child:children)deleteTree(child);f.delete();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("preparedPath",preparedPath);out.putString("appendTarget",appendTarget);out.putInt("page",page);out.putString("pendingKind",pendingKind);out.putInt("pendingPage",pendingPage);out.putString("pendingSession",pendingSession);out.putString("pendingText",pendingText);}
    @Override protected void onDestroy(){worker.shutdown();super.onDestroy();}
}
