package com.paperscan.android;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/** Replaces a scan only after every remaining page and the replacement PDF are ready. */
final class PageDeletion {
    private static final String BACKUP = "page-delete-backup-";
    private static final String STAGE = "page-delete-stage-";

    interface PdfWriter {
        void write(File originalPdf, File replacementPdf) throws IOException;
    }

    private PageDeletion() {}

    private static File pageFile(File dir, int index) {
        return new File(dir, String.format(Locale.US, "page-%03d.jpg", index + 1));
    }

    /** Recover an interrupted directory swap before opening the gallery or restoring a scan. */
    static synchronized void recover(File root) {
        File[] backups = root.listFiles((dir, name) -> name.startsWith(BACKUP + "scan-"));
        if (backups != null) {
            for (File backup : backups) {
                File original = new File(root, backup.getName().substring(BACKUP.length()));
                if (!original.exists()) {
                    // If recovery fails, keep the backup intact for the next attempt.
                    backup.renameTo(original);
                } else if (original.isDirectory() && new File(original, "document.pdf").length() > 0
                        && pageFile(original, 0).length() > 0) {
                    deleteTree(backup);
                }
            }
        }
        File[] stages = root.listFiles((dir, name) -> name.startsWith(STAGE));
        if (stages != null) for (File stage : stages) deleteTree(stage);
    }

    static synchronized void remove(File original, int count, int selected, String title,
                                    PdfWriter writer) throws IOException {
        if (count < 2 || count > 20 || selected < 0 || selected >= count
                || !original.isDirectory() || !original.getName().startsWith("scan-")) {
            throw new IOException("Invalid page selection");
        }
        rewrite(original,count,selected,title,0,null,writer);
    }

    interface PageWriter { void write(int index, File target) throws IOException; }

    static synchronized void append(File original,int count,String title,int added,
                                    PageWriter images,PdfWriter writer) throws IOException {
        if(count<1 || count>20 || added<1 || added>20-count || !original.isDirectory()
                || !original.getName().startsWith("scan-")) throw new IOException("Invalid page count");
        rewrite(original,count,-1,title,added,images,writer);
    }

    private static void rewrite(File original,int count,int selected,String title,int added,
                                PageWriter images,PdfWriter writer) throws IOException {
        File root = original.getParentFile();
        File backup = new File(root, BACKUP + original.getName());
        File stage = new File(root, STAGE + UUID.randomUUID());
        File originalPdf = new File(original, "document.pdf");
        if (backup.exists() || !originalPdf.isFile() || originalPdf.length() == 0
                || pageFile(original, count).exists()) {
            throw new IOException("Scan is incomplete or another change needs recovery");
        }

        try {
            if (!stage.mkdir()) throw new IOException("Cannot create temporary document");
            int next = 0;
            for (int i = 0; i < count; i++) {
                File source = pageFile(original, i);
                if (!source.isFile() || source.length() == 0) {
                    throw new IOException("Missing page " + (i + 1));
                }
                if (i != selected) copy(source, pageFile(stage, next++));
            }

            for(int i=0;i<added;i++){
                File target=pageFile(stage,next++);
                images.write(i,target);
                if(!target.isFile() || target.length()==0) throw new IOException("Empty added page");
            }
            if(added>0 && new File(original,"ocr.txt").isFile())
                copy(new File(original,"ocr.txt"),new File(stage,"ocr.txt"));
            File replacementPdf = new File(stage, "document.pdf");
            writer.write(originalPdf, replacementPdf);
            if (!replacementPdf.isFile() || replacementPdf.length() == 0) {
                throw new IOException("Cannot create replacement PDF");
            }
            try (FileOutputStream out = new FileOutputStream(new File(stage, "title.txt"))) {
                out.write(title.getBytes(StandardCharsets.UTF_8));
            }
            // Do not copy PDF OCR indexes or cached searchable PDFs: they describe the old pages.
            if (!original.renameTo(backup)) throw new IOException("Cannot back up document");
            if (!stage.renameTo(original)) {
                throw new IOException("Cannot replace document; original pages are backed up");
            }
            deleteTree(backup);
        } finally {
            // Roll back even when an exception occurs between the two renames.
            if (!original.exists() && backup.exists()) backup.renameTo(original);
            deleteTree(stage);
        }
    }

    private static void copy(File source, File target) throws IOException {
        try (InputStream in = new FileInputStream(source);
             OutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[65536];
            int bytes;
            while ((bytes = in.read(buffer)) != -1) out.write(buffer, 0, bytes);
        }
        if (target.length() != source.length()) throw new IOException("Incomplete page copy");
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }
}
