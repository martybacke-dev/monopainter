package io.github.mpdairy.monopaint;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java binary codec for {@link BrushCatalog} and {@link BrushSlots}.
 * Reuses {@link ToolLibrary#writeSettings} / {@link ToolLibrary#readSettings}.
 */
final class BrushSystemCodec {
    private static final int MAGIC_V1 = 0x4d504201;
    private static final int MAGIC_V2 = 0x4d504202;
    private static final int MAGIC_V3 = 0x4d504203;
    private static final int MAGIC_V4 = 0x4d504204;
    private static final int MAGIC_V5 = 0x4d504205;
    private static final int MAGIC_V6 = 0x4d504206;
    private static final int MAGIC_V7 = 0x4d504207;
    private static final int MAGIC_V8 = 0x4d504208;
    private static final int MAX_BYTES = 200_000;

    private BrushSystemCodec() { }

    static byte[] encode(BrushCatalog catalog, BrushSlots slots) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC_V8);
        out.writeInt(ToolLibrary.FORMAT);

        List<BrushCatalog.BrushEntry> all = catalog.entries();
        List<BrushCatalog.BrushEntry> builtins = new ArrayList<>();
        List<BrushCatalog.BrushEntry> customs = new ArrayList<>();
        for (BrushCatalog.BrushEntry entry : all) {
            if (entry.builtin) builtins.add(entry);
            else customs.add(entry);
        }

        out.writeInt(builtins.size());
        for (BrushCatalog.BrushEntry entry : builtins) {
            out.writeUTF(entry.id);
            out.writeBoolean(entry.favorite);
            ToolLibrary.writeSettings(out, entry.settings);
            writeNoteProfile(out, entry.noteProfile);
        }

        out.writeInt(customs.size());
        for (BrushCatalog.BrushEntry entry : customs) {
            out.writeUTF(entry.id);
            out.writeUTF(entry.name);
            out.writeUTF(entry.category);
            out.writeBoolean(entry.favorite);
            ToolLibrary.writeSettings(out, entry.defaultSettings);
            ToolLibrary.writeSettings(out, entry.settings);
            out.writeByte(entry.iconKind.ordinal());
            out.writeBoolean(entry.monoline);
            writeNoteProfile(out, entry.noteProfile);
            out.writeByte(entry.defaultMedium.ordinal());
            out.writeBoolean(entry.smoothEdges);
            out.writeBoolean(entry.directionalCalligraphy);
            out.writeByte(entry.dryMode.ordinal());
            out.writeBoolean(entry.tiltPencil);
            out.writeBoolean(entry.technicalPencil);
            out.writeBoolean(entry.technicalFineliner);
        }

        out.writeInt(slots.visibleCount());
        out.writeInt(slots.activeSlot());
        out.writeInt(slots.lastActiveSlot());
        out.writeInt(BrushSlots.MAX_SLOTS);
        for (int i = 0; i < BrushSlots.MAX_SLOTS; i++) {
            BrushSlots.Slot slot = slots.slot(i);
            List<String> ids = slot.brushIds();
            out.writeInt(slot.activeIndex);
            out.writeInt(ids.size());
            for (String id : ids) out.writeUTF(id);
        }

        out.flush();
        return bytes.toByteArray();
    }

    static Decoded decode(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new IOException("Invalid brush system size");
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
            int magic = in.readInt();
            if (magic != MAGIC_V1 && magic != MAGIC_V2 && magic != MAGIC_V3 && magic != MAGIC_V4 && magic != MAGIC_V5 && magic != MAGIC_V6 && magic != MAGIC_V7 && magic != MAGIC_V8) {
                throw new IOException("Unknown brush system format");
            }
            int settingsVersion = in.readInt();
            if (settingsVersion < 0x54535031 || settingsVersion > ToolLibrary.FORMAT) {
                throw new IOException("Unknown tool settings version in brush system");
            }

            BrushCatalog catalog = new BrushCatalog();
            int builtinCount = in.readInt();
            if (builtinCount < 0 || builtinCount > 256) throw new IOException("Invalid built-in brush count");
            for (int i = 0; i < builtinCount; i++) {
                String id = in.readUTF();
                boolean favorite = in.readBoolean();
                ToolSettings settings = ToolLibrary.readSettings(in, settingsVersion);
                NotePenProfile profile = magic >= MAGIC_V3 ? readNoteProfile(in) : null;
                BrushCatalog.BrushEntry existing = catalog.byId(id);
                if (existing != null && existing.builtin) {
                    existing.favorite = favorite;
                    if (profile != null && existing.noteProfile != null && profile.kind == existing.noteProfile.kind) {
                        existing.noteProfile = profile;
                        existing.settings = profile.toToolSettings().cursor(settings.cursorMode, settings.ignoreSystemCursor);
                    } else if (existing.noteProfile == null && BrushCatalog.isBrushTool(settings.tool)) {
                        ToolSettings normalized = settings.automaticHead();
                        if (existing.technicalPencil) {
                            int px = BrushCatalog.technicalWidthPx(BrushCatalog.technicalWidthIndex(normalized.maximum));
                            int h = BrushCatalog.TECH_GRADE_HARDNESS[BrushCatalog.technicalGradeIndex(normalized.hardness)];
                            normalized = normalized.size(px).minimum(px).options(px, true, false)
                                    .hardness(h).grain(0).pressureResponse(BrushCatalog.TECH_PRESSURE_SENSITIVITY).strength(0);
                        } else if (existing.technicalFineliner) {
                            int px = BrushCatalog.finelinerWidthPx(BrushCatalog.finelinerWidthIndex(normalized.maximum));
                            normalized = normalized.head(ToolSettings.Head.ROUND).size(px).minimum(px)
                                    .pressureResponse(existing.defaultSettings.pressureResponse);
                        } else if (existing.monoline) {
                            if (normalized.minimum != normalized.maximum) {
                                normalized = normalized.minimum(normalized.maximum);
                            }
                            if (normalized.pressureResponse != existing.defaultSettings.pressureResponse) {
                                normalized = normalized.pressureResponse(existing.defaultSettings.pressureResponse);
                            }
                        }
                        if (!existing.supportsOilPaint() && normalized.limitsPaint()) {
                            normalized = normalized.oilPaint(false);
                        }
                        existing.settings = normalized;
                    }
                }
            }

            int customCount = in.readInt();
            if (customCount < 0 || customCount > BrushCatalog.MAX_CUSTOM_BRUSHES) {
                throw new IOException("Invalid custom brush count");
            }
            for (int i = 0; i < customCount; i++) {
                String id = in.readUTF();
                String name = in.readUTF();
                String category = in.readUTF();
                boolean favorite = in.readBoolean();
                ToolSettings defaults = ToolLibrary.readSettings(in, settingsVersion);
                ToolSettings current = ToolLibrary.readSettings(in, settingsVersion);
                BrushCatalog.IconKind iconKind = BrushCatalog.IconKind.DEFAULT;
                boolean monoline = false;
                if (magic >= MAGIC_V2) {
                    int ord = in.readUnsignedByte();
                    BrushCatalog.IconKind[] kinds = BrushCatalog.IconKind.values();
                    if (ord >= kinds.length) throw new IOException("Unknown brush icon kind");
                    iconKind = kinds[ord];
                    monoline = in.readBoolean();
                }
                NotePenProfile profile = magic >= MAGIC_V3 ? readNoteProfile(in) : null;
                BrushCatalog.MediumMode defaultMedium = BrushCatalog.MediumMode.NONE;
                boolean smoothEdges = false;
                boolean directionalCalligraphy = profile != null && profile.kind == NotePenProfile.Kind.CALLIGRAPHY_PEN;
                if (magic >= MAGIC_V4) {
                    int mOrd = in.readUnsignedByte();
                    BrushCatalog.MediumMode[] modes = BrushCatalog.MediumMode.values();
                    if (mOrd >= modes.length) throw new IOException("Unknown brush medium mode");
                    defaultMedium = modes[mOrd];
                    smoothEdges = in.readBoolean();
                    directionalCalligraphy = in.readBoolean();
                }
                BrushCatalog.DryMode dryMode = BrushCatalog.DryMode.BRISTLE;
                if (magic >= MAGIC_V5) {
                    int dOrd = in.readUnsignedByte();
                    BrushCatalog.DryMode[] dModes = BrushCatalog.DryMode.values();
                    if (dOrd >= dModes.length) throw new IOException("Unknown brush dry mode");
                    dryMode = dModes[dOrd];
                }
                boolean tiltPencil = magic >= MAGIC_V6 && in.readBoolean();
                boolean technicalPencil = magic >= MAGIC_V7 && in.readBoolean();
                boolean technicalFineliner = magic >= MAGIC_V8 && in.readBoolean();
                if (profile != null) current = profile.toToolSettings().cursor(current.cursorMode, current.ignoreSystemCursor);
                catalog.addCustom(id, name, category, favorite, defaults, current, iconKind, monoline, profile,
                        defaultMedium, smoothEdges, directionalCalligraphy, dryMode, tiltPencil, technicalPencil, technicalFineliner);
            }

            int visibleCount = in.readInt();
            int activeSlot = in.readInt();
            int lastActiveSlot = in.readInt();
            int storedSlotCount = in.readInt();
            if (storedSlotCount < 1 || storedSlotCount > BrushSlots.MAX_SLOTS) {
                throw new IOException("Invalid brush slot count");
            }

            BrushSlots slots = new BrushSlots(visibleCount);
            for (int i = 0; i < storedSlotCount; i++) {
                int activeIndex = in.readInt();
                int subCount = in.readInt();
                if (subCount < 1 || subCount > BrushSlots.MAX_SUB_BRUSHES) {
                    throw new IOException("Invalid sub-brush count");
                }
                List<String> ids = new ArrayList<>(subCount);
                for (int j = 0; j < subCount; j++) {
                    String bid = in.readUTF();
                    if ("builtin:dry_test_pencil".equals(bid)) bid = BrushCatalog.ID_DRY_HB;
                    ids.add(bid);
                }
                slots.restoreSlotState(i, activeIndex, ids);
            }
            slots.sanitizeAgainst(catalog);
            slots.restoreActiveState(activeSlot, lastActiveSlot);

            if (in.read() != -1) throw new IOException("Extra brush system data");
            return new Decoded(catalog, slots);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid brush system data", invalid);
        }
    }

    private static void writeNoteProfile(DataOutputStream out, NotePenProfile profile) throws IOException {
        out.writeBoolean(profile != null);
        if (profile == null) return;
        out.writeByte(profile.kind.ordinal());
        out.writeInt(profile.activeIndex());
        int count = profile.presetCount();
        out.writeInt(count);
        for (int i = 0; i < count; i++) {
            out.writeInt(profile.widthTenths(i));
            out.writeInt(profile.shade(i));
        }
    }

    private static NotePenProfile readNoteProfile(DataInputStream in) throws IOException {
        if (!in.readBoolean()) return null;
        int ord = in.readUnsignedByte();
        NotePenProfile.Kind[] kinds = NotePenProfile.Kind.values();
        if (ord >= kinds.length) throw new IOException("Unknown Note pen kind");
        int activeIndex = in.readInt();
        int count = in.readInt();
        if (count < 1 || count > 8) throw new IOException("Invalid Note pen preset count");
        int[] widths = new int[count];
        int[] shades = new int[count];
        for (int i = 0; i < count; i++) {
            widths[i] = in.readInt();
            shades[i] = in.readInt();
        }
        return NotePenProfile.restore(kinds[ord], activeIndex, widths, shades);
    }

    static final class Decoded {
        final BrushCatalog catalog;
        final BrushSlots slots;

        Decoded(BrushCatalog catalog, BrushSlots slots) {
            this.catalog = catalog;
            this.slots = slots;
        }
    }
}
