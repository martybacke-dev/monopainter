package io.github.mpdairy.monopaint;

import java.io.*;
import java.util.Arrays;

public final class BookChecks {
    public static void main(String[] args) throws Exception {
        ToneDocument first=new ToneDocument(137,95);mark(first,10,10,80);
        DrawingBook book=new DrawingBook(first);book.addPage();mark(book.current(),30,40,182);
        check(book.count()==2&&book.index()==1&&book.current().tone(10,10)==255,"New page is blank and selected");
        book.select(0);check(book.current().tone(10,10)==80&&book.current().canUndo(),"Recent page retains tones and undo");
        book.select(1);check(book.current().tone(30,40)==182,"Second page retained");
        book.current().clear();book.select(0);check(book.current().tone(10,10)==80,"Clear never touches other pages");
        for(int i=0;i<5;i++){book.addPage();mark(book.current(),i,i,100+i);}
        book.select(0);check(book.current().tone(10,10)==80,"Evicted page decodes correctly");
        book.select(3);byte[] active=book.current().snapshot();DrawingBook.Snapshot snapshot=book.snapshot();mark(book.current(),80,80,0);
        ByteArrayOutputStream out=new ByteArrayOutputStream();BookCodec.write(out,snapshot);byte[] zip=out.toByteArray();
        check(zip[0]=='P'&&zip[1]=='K',"All pages are in one ZIP-based file");
        int[] bulkBytes={0};
        BookCodec.write(new OutputStream() {
            @Override public void write(int value){}
            @Override public void write(byte[] bytes,int offset,int length){bulkBytes[0]+=length;}
        },snapshot);
        int packedBytes=0;
        try(java.util.zip.ZipInputStream entries=new java.util.zip.ZipInputStream(new ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry;while((entry=entries.getNextEntry())!=null)packedBytes+=entry.getSize();
        }
        check(bulkBytes[0]>=packedBytes,"Archive payload uses bulk writes for tablet storage");
        DrawingBook restored=BookCodec.read(new ByteArrayInputStream(zip));
        check(restored.count()==7&&restored.index()==3&&Arrays.equals(active,restored.current().snapshot()),"Immutable snapshot retains count and active page");
        restored.select(0);check(restored.current().tone(10,10)==80,"Page order and tones survive");
        for(int i=2;i<7;i++){restored.select(i);check(restored.current().tone(i-2,i-2)==100+i-2,"Every page survives save/open");}
        check(BookCodec.readFirstPage(new ByteArrayInputStream(zip)).tone(10,10)==80,"Preview reads only page one");
        DrawingBook.Snapshot pages=restored.snapshot();
        check(pages.page(0).tone(10,10)==80&&pages.page(pages.index).tone(4,4)==104&&restored.index()==6,"Snapshot pages decode without selecting");
        check((restored.current().exportPixels(true)[4*restored.width+4]&0xff)==DotPattern.exportGray(104),"Export pixels use calibrated tones");
        ByteArrayOutputStream legacy=new ByteArrayOutputStream();DocumentCodec.write(legacy,first.width,first.height,first.snapshot());
        DrawingBook old=BookCodec.read(new ByteArrayInputStream(legacy.toByteArray()));
        check(old.count()==1&&Arrays.equals(first.snapshot(),old.current().snapshot()),"Older drawings open as page one");
        check(Arrays.equals(first.snapshot(),BookCodec.readFirstPage(new ByteArrayInputStream(legacy.toByteArray())).snapshot()),"Older drawings preview page one");
        legacy.reset();first.setLayerOpacity(0,43);DocumentCodec.write(legacy,first.layerSnapshot());
        check(BookCodec.read(new ByteArrayInputStream(legacy.toByteArray())).current().layerOpacity(0)==43,"Standalone opacity page imports");
        for(int length:new int[]{0,10,zip.length-1,zip.length-22})reject(Arrays.copyOf(zip,length));
        byte[] broken=zip.clone();broken[50]^=1;reject(broken);
        DrawingBook many=new DrawingBook(new ToneDocument(2,2));for(int i=1;i<DrawingBook.MAX_PAGES;i++)many.addPage();
        try{many.addPage();throw new AssertionError("Page limit ignored");}catch(IOException expected){}
        check(many.count()==DrawingBook.MAX_PAGES,"Page-limit failure preserves existing pages");
        packedPageReuse();
        duplicate();
        delete();
        reorderAndMultiDelete();
        insertBeforeAfterAndCount();
        diskOffloadAndPresets();
        perPageToolState();
        System.out.println("PASS: blank pages, duplicated and deleted pages, navigation/cache, isolated clear, recent undo, immutable ZIP saves, legacy import, disk offloading, presets, per-page tool state, and damaged-archive rejection");
    }
    private static void duplicate() throws Exception {
        DrawingBook book=new DrawingBook(new ToneDocument(41,23));
        for(int i=0;i<4;i++){if(i>0)book.addPage();mark(book.current(),i,i,100+i);}
        book.select(1);book.setCanvasChoice(2);book.current().addLayer();mark(book.current(),9,9,40);
        book.duplicatePage();
        check(book.count()==5&&book.index()==2,"The copy follows its page and is selected");
        check(book.current().compositeTone(1,1)==101&&book.current().layerCount()==2&&book.current().tone(9,9)==40,"The copy keeps every layer");
        check(!book.current().canUndo()&&book.canvasChoice()==2&&book.unsaved(),"The copy starts its own history, keeps the canvas and needs saving");
        mark(book.current(),5,5,0);book.select(1);
        check(book.current().tone(5,5)==255&&book.current().tone(9,9)==40&&book.current().canUndo(),"The original keeps its tones and history");
        for(int i=2;i<4;i++){book.select(i+1);check(book.current().tone(i,i)==100+i,"Later pages move back one");}
        book.select(2);check(book.current().tone(5,5)==0,"Edits to the copy stay on the copy");
        DrawingBook full=new DrawingBook(new ToneDocument(2,2));for(int i=1;i<DrawingBook.MAX_PAGES;i++)full.addPage();
        try{full.duplicatePage();throw new AssertionError("Page limit ignored by duplicate");}catch(IOException expected){}
        check(full.count()==DrawingBook.MAX_PAGES,"Duplicate respects the page limit");
    }
    private static void delete() throws Exception {
        DrawingBook book=new DrawingBook(new ToneDocument(41,23));
        for(int i=0;i<4;i++){if(i>0)book.addPage();mark(book.current(),i,i,100+i);book.setCanvasChoice(i%3);}
        book.select(1);mark(book.current(),7,7,30);
        book.deletePage();
        check(book.count()==3&&book.index()==1&&book.current().tone(2,2)==102&&book.canvasChoice()==2,"The next page takes the deleted page's place");
        check(book.unsaved(),"Deleting a page needs saving");
        book.select(0);check(book.current().tone(0,0)==100&&book.canvasChoice()==0,"Earlier pages stay");
        book.select(2);check(book.current().tone(3,3)==103&&book.canvasChoice()==0,"Later pages move forward one");
        book.deletePage();
        check(book.count()==2&&book.index()==1&&book.current().tone(2,2)==102,"Deleting the last page shows the one before");
        for(int i=0;i<2;i++){book.select(i);check(book.current().tone(7,7)==255,"The deleted page's tones are gone");}
        book.deletePage();
        try{book.deletePage();throw new AssertionError("Deleted the only page");}catch(IOException expected){}
        check(book.count()==1&&book.current().tone(0,0)==100,"A painting keeps its only page");
    }
    private static void packedPageReuse() throws Exception {
        DrawingBook book=new DrawingBook(new ToneDocument(37,29));
        mark(book.current(),4,5,60);book.addPage();book.select(0);
        byte[] packed=book.snapshot().packedActivePage;
        check(packed!=null,"Saved page has reusable compressed data");
        book.select(1);book.select(0);
        check(book.snapshot().packedActivePage==packed,"Unchanged browsing reuses the exact compressed page");
        ToneDocument doc=book.current();
        Runnable[] edits={
            () -> mark(doc,5,6,90), () -> doc.undo(), () -> doc.redo(),
            () -> doc.addLayer(), () -> doc.renameLayer("Ink"),
            () -> doc.setLayerVisible(1,false), () -> doc.selectLayer(0),
            () -> doc.moveLayer(1), () -> doc.removeLayer(),
            () -> doc.undo(), () -> doc.redo(), () -> doc.setLayerVisible(doc.activeLayer(),true), () -> doc.clear(),
            () -> {doc.begin();doc.paintTone(2,2,17);doc.cancel();}
        };
        for(Runnable edit:edits) {
            edit.run();
            check(book.snapshot().packedActivePage==null,"Pixel, metadata and history changes invalidate packed data");
            byte[] expected=DrawingBook.encode(doc);
            DrawingBook.Snapshot snapshot=book.snapshot();
            book.select(1);book.select(0);
            check(Arrays.equals(expected,book.snapshot().packedActivePage),"Navigation stores the latest page state");
            ByteArrayOutputStream saved=new ByteArrayOutputStream();BookCodec.write(saved,snapshot);
            DrawingBook restored=BookCodec.read(new ByteArrayInputStream(saved.toByteArray()));
            check(Arrays.equals(expected,DrawingBook.encode(restored.current())),"Autosave preserves modified page state");
        }
        book.addPage();book.addPage();book.select(0);
        check(book.snapshot().packedActivePage!=null,"Decoded evicted pages reuse their compressed data");
        DrawingBook.Snapshot stable=book.snapshot();
        mark(book.current(),3,3,0);
        ByteArrayOutputStream saved=new ByteArrayOutputStream();BookCodec.write(saved,stable);
        check(BookCodec.read(new ByteArrayInputStream(saved.toByteArray())).current().tone(3,3)==255,
                "Reused compressed snapshot stays immutable after later edits");
    }
    private static void reorderAndMultiDelete() throws Exception {
        // Pure moveTargetIndex math: pages [0, 1, 2, 3, 4]
        check(DrawingBook.moveTargetIndex(0, 3, true) == 2, "Move 1 before 4 -> pos 3 (idx 2)");
        check(DrawingBook.moveTargetIndex(2, 3, true) == 2, "Move 3 before 4 -> already there");
        check(DrawingBook.moveTargetIndex(4, 1, true) == 1, "Move 5 before 2 -> pos 2 (idx 1)");
        check(DrawingBook.moveTargetIndex(0, 3, false) == 3, "Move 1 after 4 -> pos 4 (idx 3)");
        check(DrawingBook.moveTargetIndex(4, 1, false) == 2, "Move 5 after 2 -> pos 3 (idx 2)");
        check(DrawingBook.moveTargetIndex(2, 1, false) == 2, "Move 3 after 2 -> already there");
        check(DrawingBook.moveTargetIndex(2, 2, true) == 2 && DrawingBook.moveTargetIndex(2, 2, false) == 2,
                "Move page relative to itself is a no-op");

        DrawingBook book = new DrawingBook(new ToneDocument(41, 23));
        for (int i = 0; i < 5; i++) {
            if (i > 0) book.addPage();
            mark(book.current(), i, i, 100 + i);
            book.setCanvasChoice(i % 3);
        }
        // Active is 4 (tone 104). Move page 4 before page 2 (idx 1) -> [0, 4, 1, 2, 3]
        check(book.movePage(4, 1), "Move active page backward succeeds");
        check(book.index() == 1 && book.current().tone(4, 4) == 104 && book.canvasChoice() == 1,
                "Active page follows its new index with tones and canvas choice");
        // Move non-active page 0 after page 3 (idx 3) -> [4, 1, 2, 0, 3]; active (was 1) -> 0
        check(book.movePage(0, 3), "Move non-active page past active page succeeds");
        check(book.index() == 0 && book.current().tone(4, 4) == 104,
                "Active index adjusts when earlier page moves past it");
        int[] expectedTones = {104, 101, 102, 100, 103};
        int[] expectedCoords = {4, 1, 2, 0, 3};
        for (int i = 0; i < 5; i++) {
            book.select(i);
            check(book.current().tone(expectedCoords[i], expectedCoords[i]) == expectedTones[i],
                    "Reordered page " + i + " has expected artwork");
        }
        // Duplicate non-active page 1 (tone 101) while active is 4 (tone 103)
        book.select(4);
        book.duplicatePageAt(1);
        check(book.count() == 6 && book.index() == 5 && book.current().tone(3, 3) == 103,
                "duplicatePageAt keeps active page selected at shifted index");
        book.select(2);
        check(book.current().tone(1, 1) == 101, "Duplicated page has source page tones");

        // Multi-delete: delete pages 0, 2, 5 while active is 2 -> remaining are old 1(101), 3(102), 4(100)
        book.select(2);
        book.deletePages(new int[]{0, 2, 5});
        check(book.count() == 3 && book.index() == 1 && book.current().tone(2, 2) == 102,
                "Multi-delete selects nearest surviving page after deleted active page");
        book.select(0); check(book.current().tone(1, 1) == 101, "Surviving page 0 intact");
        book.select(2); check(book.current().tone(0, 0) == 100, "Surviving page 2 intact");

        try {
            book.deletePages(new int[]{0, 1, 2});
            throw new AssertionError("Allowed deleting all pages");
        } catch (IOException expected) { }
        check(book.count() == 3, "Failed delete-all preserves book");
    }

    private static void insertBeforeAfterAndCount() throws Exception {
        DrawingBook book = new DrawingBook(new ToneDocument(37, 29));
        mark(book.current(), 1, 1, 80);
        book.addPage();
        mark(book.current(), 2, 2, 90);
        // Book is [P0(80), P1(90)], select P0
        book.select(0);
        // Add 2 pages AFTER current (default): [P0(80), New1, New2, P1(90)], active = 1 (New1)
        book.addPages(false, 2);
        check(book.count() == 4 && book.index() == 1 && book.current().tone(1, 1) == 255,
                "Add 2 pages after current selects first inserted blank page");
        book.select(0); check(book.current().tone(1, 1) == 80, "Original page 0 stays before inserted pages");
        book.select(3); check(book.current().tone(2, 2) == 90, "Original page 1 shifts after inserted pages");

        // Add 3 pages BEFORE current (page 3): [P0, New1, New2, B1, B2, B3, P1(90)], active = 3 (B1)
        book.addPages(true, 3);
        check(book.count() == 7 && book.index() == 3 && book.current().tone(2, 2) == 255,
                "Add 3 pages before current selects first inserted blank page");
        book.select(6); check(book.current().tone(2, 2) == 90, "Original page shifts right by 3");

        // Verify ZIP save/load round-trip with shared blank refs
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BookCodec.write(out, book.snapshot());
        DrawingBook restored = BookCodec.read(new ByteArrayInputStream(out.toByteArray()));
        check(restored.count() == 7 && restored.index() == 6 && restored.current().tone(2, 2) == 90,
                "Multi-inserted pages survive ZIP round-trip");

        // Respect MAX_PAGES limit
        DrawingBook nearlyFull = new DrawingBook(new ToneDocument(4, 4));
        nearlyFull.addPages(false, DrawingBook.MAX_PAGES - 2);
        check(nearlyFull.count() == DrawingBook.MAX_PAGES - 1, "Can insert up to MAX_PAGES - 1");
        try {
            nearlyFull.addPages(false, 2);
            throw new AssertionError("Allowed exceeding MAX_PAGES");
        } catch (IOException expected) { }
        check(nearlyFull.count() == DrawingBook.MAX_PAGES - 1, "Failed insert preserves book");
    }

    private static void diskOffloadAndPresets() throws Exception {
        java.util.List<PagePresets.Preset> manta=PagePresets.forScreen(1920,2560);
        check(manta.size()>=3,"Manta has screen, intermediate, and largest presets");
        check(manta.get(0).width==1920 && manta.get(0).height==2560,"Screen preset matches Manta");
        check(manta.get(manta.size()-1).width==3000 && manta.get(manta.size()-1).height==4000,"Largest preset is 3000x4000");
        check(PagePresets.validate(1920,2560,1920,2560)==null,"Screen size valid");
        check(PagePresets.validate(1919,2560,1920,2560)!=null,"Smaller than screen rejected");
        check(PagePresets.validate(3000,4000,1920,2560)==null,"12 MP max valid");
        check(PagePresets.validate(4000,4000,1920,2560)!=null,"Above 12 MP rejected");

        File dir=java.nio.file.Files.createTempDirectory("mp_pagestore").toFile();
        try {
            PageStore store=new PageStore(new File(dir,"pages"));
            DrawingBook book=new DrawingBook(new ToneDocument(97,61),store);
            mark(book.current(),5,5,40);
            for(int i=1;i<10;i++) { book.addPage(); mark(book.current(),i,i,50+i); }
            book.select(0);
            check(book.current().tone(5,5)==40,"Disk-backed page 0 retained");
            // O(1) incremental recovery round-trip
            ByteArrayOutputStream idx=new ByteArrayOutputStream();
            java.util.Set<String> keep=RecoveryCodec.writeIndex(idx,book.snapshot(),"test/book",store);
            check(keep.size()==10,"All 10 pages referenced on disk");
            RecoveryCodec.Recovered rec=RecoveryCodec.readIndex(new ByteArrayInputStream(idx.toByteArray()),store);
            check(rec.path.equals("test/book") && rec.book.count()==10 && rec.book.index()==0,"Incremental recovery restores metadata");
            check(rec.book.current().tone(5,5)==40,"Active page restored from disk");
            rec.book.select(7); check(rec.book.current().tone(7,7)==57,"Inactive page restored on demand");
            // File-based BookCodec.open round-trip
            File zipFile=new File(dir,"painting.mpaint");
            try(FileOutputStream out=new FileOutputStream(zipFile)) { BookCodec.write(out,rec.book.snapshot()); }
            DrawingBook reopened=BookCodec.open(zipFile,store);
            check(reopened.count()==10 && reopened.index()==7 && reopened.current().tone(7,7)==57,"ZipFile open restores active page");
            // Predictive preload hit and idle eviction
            PageStore.PageRef cand=reopened.preloadCandidate(8);
            check(cand!=null,"Adjacent inactive page is a preload candidate");
            try(InputStream in=cand.open()) { reopened.putPreloaded(8,DocumentCodec.read(in)); }
            check(reopened.cachedPageCount()==2,"Preloaded page counted in cached pages");
            reopened.select(8); check(reopened.current().tone(8,8)==58,"Selecting preloaded page uses it seamlessly");
            PageStore.PageRef nextCand=reopened.preloadCandidate(9);
            try(InputStream in=nextCand.open()) { reopened.putPreloaded(9,DocumentCodec.read(in)); }
            reopened.clearPreloaded();
            check(reopened.preloadCandidate(9)!=null,"Clearing preloaded releases page from memory");
            reopened.select(0); check(reopened.current().tone(5,5)==40,"ZipFile open restores inactive page");
        } finally {
            deleteTree(dir);
        }
    }
    private static void perPageToolState() throws Exception {
        DrawingBook book = new DrawingBook(new ToneDocument(24, 24));
        check(!book.unsaved(), "Fresh book starts saved");
        PaintState paint = new PaintState();
        ToolLibrary library = new ToolLibrary();
        BrushCatalog catalog = new BrushCatalog();
        BrushSlots slots = new BrushSlots(6);

        // Page 0: Round brush size 22, gray 40, opaque, dry (wetness 0).
        slots.selectSlot(0);
        BrushCatalog.BrushEntry round = catalog.require(slots.activeBrushId(0));
        catalog.edit(round.id, round.settings.size(22).minimum(4));
        library.edit(round.settings);
        paint.gray = 40;
        paint.transparentPaint = false;
        paint.watercolor = false;
        paint.wetCanvas = false;
        paint.wetness = 0;
        paint.eraseMode = false;
        paint.maskingFluid = false;
        book.setToolState(PageToolState.capture(paint, library, catalog, slots));
        check(!book.unsaved(), "Remembering per-page tool state does not mark book unsaved");

        // Page 1: Same Round brush at size 84, gray 190, transparent + watercolor, wet (wetness 80).
        book.addPage();
        check(book.toolState() == null, "New blank page has no saved tool state yet");
        catalog.edit(round.id, round.settings.size(84).minimum(12));
        library.edit(round.settings);
        paint.gray = 190;
        paint.transparentPaint = true;
        paint.watercolor = true;
        paint.wetCanvas = true;
        paint.wetness = 80;
        book.setToolState(PageToolState.capture(paint, library, catalog, slots));

        // Page 2: Utility tool (Eraser) with size 44 and maskingFluid = true.
        book.addPage();
        slots.clearActiveSlot();
        library.select(ToolSettings.Tool.ERASER);
        library.edit(library.current().size(44));
        paint.gray = 120;
        paint.transparentPaint = false;
        paint.watercolor = false;
        paint.wetCanvas = false;
        paint.wetness = 15;
        paint.maskingFluid = true;
        book.setToolState(PageToolState.capture(paint, library, catalog, slots));

        // Switch back to Page 0 -> restores Round brush size 22, gray 40, opaque, wetness 0.
        book.select(0);
        book.toolState().restore(paint, library, catalog, slots);
        check(slots.activeSlot() == 0 && BrushCatalog.ID_ROUND_BRUSH.equals(slots.activeBrushId()), "Page 0 brush restored");
        check(library.current().maximum == 22 && library.current().minimum == 4, "Page 0 brush settings restored");
        check(paint.gray == 40 && !paint.transparentPaint && !paint.watercolor && !paint.wetCanvas && paint.wetness == 0 && !paint.maskingFluid,
                "Page 0 color, opaque, and wetness restored");

        // Switch to Page 1 -> restores Round brush size 84, gray 190, transparent watercolor, wetness 80.
        book.select(1);
        book.toolState().restore(paint, library, catalog, slots);
        check(slots.activeSlot() == 0 && library.current().maximum == 84 && library.current().minimum == 12, "Page 1 brush settings restored");
        check(paint.gray == 190 && paint.transparentPaint && paint.watercolor && paint.wetCanvas && paint.wetness == 80,
                "Page 1 color, transparency, watercolor, and wetness restored");

        // Switch to Page 2 -> restores utility tool Eraser size 44, wetness 15, maskingFluid.
        book.select(2);
        book.toolState().restore(paint, library, catalog, slots);
        check(slots.activeSlot() == -1 && library.current().tool == ToolSettings.Tool.ERASER && library.current().maximum == 44,
                "Page 2 utility tool restored");
        check(paint.wetness == 15 && paint.maskingFluid, "Page 2 wetness and masking restored");

        // Move page 0 to index 2 -> page 0's state moves with it.
        check(book.movePage(0, 2), "Move page succeeds");
        check(book.toolStateAt(2) != null && book.toolStateAt(2).gray == 40, "Moved page carries its tool state");
        check(book.toolStateAt(0) != null && book.toolStateAt(0).gray == 190, "Shifted page keeps its tool state");

        // Duplicate page 0 -> copy inherits page 0's tool state.
        book.duplicatePageAt(0);
        check(book.toolStateAt(1) != null && book.toolStateAt(1).gray == 190 && book.toolStateAt(1).wetness == 80,
                "Duplicated page inherits source tool state");

        // Delete page 1 -> remaining states stay aligned.
        book.deletePages(new int[]{1});
        check(book.count() == 3 && book.toolStateAt(2).gray == 40, "Delete keeps remaining page tool states aligned");

        // Save/reopen wipes per-page tool states (session-only).
        ByteArrayOutputStream saved = new ByteArrayOutputStream();
        BookCodec.write(saved, book.snapshot());
        DrawingBook reopened = BookCodec.read(new ByteArrayInputStream(saved.toByteArray()));
        for (int i = 0; i < reopened.count(); i++) {
            check(reopened.toolStateAt(i) == null, "Reopened painting starts with wiped per-page tool states");
        }

        // Max-capacity 200-page test.
        DrawingBook maxBook = new DrawingBook(new ToneDocument(4, 4));
        maxBook.insertPages(1, DrawingBook.MAX_PAGES - 1, null);
        check(maxBook.count() == DrawingBook.MAX_PAGES, "Max-capacity book created");
        for (int i = 0; i < DrawingBook.MAX_PAGES; i++) {
            maxBook.select(i);
            paint.gray = i;
            paint.wetness = i % 101;
            paint.transparentPaint = (i % 2 == 0);
            maxBook.setToolState(PageToolState.capture(paint, library, catalog, slots));
        }
        maxBook.select(0);
        maxBook.toolState().restore(paint, library, catalog, slots);
        check(paint.gray == 0 && paint.wetness == 0 && paint.transparentPaint, "Page 0 intact at 200-page capacity");
        maxBook.select(199);
        maxBook.toolState().restore(paint, library, catalog, slots);
        check(paint.gray == 199 && paint.wetness == 98 && !paint.transparentPaint, "Page 199 intact at 200-page capacity");
    }
    private static void deleteTree(File f) {
        File[] children=f.listFiles();
        if(children!=null) for(File c:children) deleteTree(c);
        f.delete();
    }
    private static void mark(ToneDocument d,int x,int y,int gray){d.begin();d.setTone(x,y,gray);d.finish();}
    private static void reject(byte[] data) throws Exception {
        try{BookCodec.read(new ByteArrayInputStream(data));throw new AssertionError("Damaged archive accepted");}catch(IOException expected){}
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
