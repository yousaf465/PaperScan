# PaperScan

Android document scanner: automatic crop, multi-page scanning, local document gallery with thumbnails, search by name or recognized text, rename and delete. JPEG/PNG export for current page, searchable PDF export for all pages and editable English OCR/TXT export. Searchable PDF runs OCR on export and preserves page images; edited TXT does not change the spatial OCR layer. Results depend on OCR accuracy. Documents are kept in private app storage until deleted or the app is uninstalled. Existing saved scans are recognized when an in-place update is possible.

Android 6.0+, Google Play services and 1.7 GB RAM. Scanner may require an initial download.

## Updating PaperScan
PaperScan Stable installs alongside legacy versions through 1.8 because their APK signing keys varied. Keep the old app installed. Open each scan there and share JPEG (all pages for multi-page documents) to PaperScan Stable. Check the imported pages before removing anything. Titles and edited OCR text do not transfer. Future Stable releases verify the package, signing certificate and increasing version code.

## Share scanned files
Tap Share scanned files or long press a document in the gallery and choose Share. Send searchable PDFs, current/all page JPEG or PNG images, or recognized TXT using Android's share sheet. Supported destinations depend on installed apps. Temporary share copies are stored in private cache and older copies are removed on subsequent sharing; recipients receive read-only content URI access. No storage permission is required.

## Delete individual pages
Open a multi-page scan from the gallery (or just after scanning), use Previous/Next to select a page, and tap **Delete this page**. Confirm to remove that page from the same document. Remaining pages retain their order and original JPEG data; page numbers, the PDF and gallery count are updated. OCR text and cached searchable PDFs are cleared so they can be regenerated for the new page set. The last page cannot be deleted this way; use Delete current document instead. Previously exported copies are unaffected.
