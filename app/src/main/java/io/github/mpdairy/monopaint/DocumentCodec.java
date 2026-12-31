package io.github.mpdairy.monopaint;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Versioned, bounded, checksummed logical document; never stores display dots. */
final class DocumentCodec {
    private static final int MAGIC = 0x54534d31; // TSM1
    private static final int LAYER_MAGIC = 0x54534d32; // TSM2
    private static final int OPACITY_MAGIC = 0x54534d33; // TSM3
    /** TSM3 followed by the page's masking fluid; pages without any keep writing TSM3. */
    private static final int MASK_MAGIC = 0x54534d34; // TSM4
    /** Adds per-page paper texture metadata (type, strength, scale) and optional mask; untextured pages keep writing TSM3/TSM4. */
    private static final int TEXTURE_MAGIC = 0x54534d35; // TSM5
    /** Adds per-page drawing guide metadata alongside optional mask and paper texture. */
    private static final int GUIDE_MAGIC = 0x54534d36; // TSM6
    static void write(OutputStream stream, ToneDocument.Snapshot snapshot) throws IOException {
        boolean textured = snapshot.paperTexture != null && snapshot.paperTexture.isActive();
        boolean guided = snapshot.guide != null && snapshot.guide.isStored();
        DataOutputStream header=new DataOutputStream(stream);
        header.writeInt(guided ? GUIDE_MAGIC : textured ? TEXTURE_MAGIC : snapshot.mask != null ? MASK_MAGIC : OPACITY_MAGIC);
        header.writeInt(snapshot.width); header.writeInt(snapshot.height);
        java.util.zip.Deflater deflater=new java.util.zip.Deflater();
        try {
            DeflaterOutputStream compressed=new DeflaterOutputStream(stream,deflater);
            CRC32 crc=new CRC32();
            DataOutputStream data=new DataOutputStream(new java.util.zip.CheckedOutputStream(compressed,crc));
            if (guided) {
                data.writeBoolean(snapshot.mask != null);
                data.writeBoolean(textured);
                if (textured) {
                    data.writeByte(snapshot.paperTexture.type.ordinal());
                    data.writeByte(snapshot.paperTexture.strength);
                    data.writeShort(snapshot.paperTexture.scale);
                }
                writeGuide(data, snapshot.guide);
            } else if (textured) {
                data.writeBoolean(snapshot.mask != null);
                data.writeByte(snapshot.paperTexture.type.ordinal());
                data.writeByte(snapshot.paperTexture.strength);
                data.writeShort(snapshot.paperTexture.scale);
            }
            data.writeInt(snapshot.layers.size()); data.writeInt(snapshot.active);
            for(ToneDocument.Layer layer:snapshot.layers) {
                data.writeUTF(layer.name); data.writeBoolean(layer.visible); data.writeByte(layer.opacity);
                data.write(layer.tones); data.write(layer.alpha);
            }
            if(snapshot.mask!=null) { data.write(snapshot.mask.tones); data.write(snapshot.mask.alpha); }
            data.flush(); new DataOutputStream(compressed).writeLong(crc.getValue());
            compressed.finish(); compressed.flush();
        } finally { deflater.end(); }
    }
    private static void writeGuide(DataOutputStream data, DrawingGuide.Config g) throws IOException {
        data.writeByte(2); // guide block format version (v2 adds lineThickness)
        data.writeByte(g.type.ordinal());
        int flags = (g.visible ? 1 : 0)
                | (g.locked ? 2 : 0)
                | (g.aboveArtwork ? 4 : 0)
                | (g.dots ? 8 : 0)
                | (g.isoVerticals ? 16 : 0)
                | (g.showHorizon ? 32 : 0)
                | (g.lockHorizon ? 64 : 0);
        data.writeByte(flags);
        data.writeByte(g.opacity);
        data.writeShort(g.spacing);
        data.writeFloat(g.angleDeg);
        data.writeFloat(g.isoAngleDeg);
        data.writeByte(g.curvilinearVariant.ordinal());
        data.writeByte(g.curvilinearBands);
        data.writeByte(g.perspectiveRays);
        data.writeFloat(g.originX); data.writeFloat(g.originY); data.writeFloat(g.radius);
        data.writeFloat(g.vp1X); data.writeFloat(g.vp1Y);
        data.writeFloat(g.vp2X); data.writeFloat(g.vp2Y);
        data.writeFloat(g.vp3X); data.writeFloat(g.vp3Y);
        data.writeByte(g.lineThickness);
    }
    private static DrawingGuide.Config readGuide(DataInputStream data) throws IOException {
        int version = data.readUnsignedByte();
        if (version != 1 && version != 2) throw new IOException("Unsupported drawing guide version");
        int typeOrd = data.readUnsignedByte();
        DrawingGuide.Type[] types = DrawingGuide.Type.values();
        if (typeOrd >= types.length) throw new IOException("Invalid drawing guide type");
        int flags = data.readUnsignedByte();
        int opacity = data.readUnsignedByte();
        int spacing = data.readUnsignedShort();
        float angleDeg = data.readFloat();
        float isoAngleDeg = data.readFloat();
        int variantOrd = data.readUnsignedByte();
        DrawingGuide.CurvilinearVariant[] variants = DrawingGuide.CurvilinearVariant.values();
        if (variantOrd >= variants.length) throw new IOException("Invalid curvilinear guide variant");
        int bands = data.readUnsignedByte();
        int rays = data.readUnsignedByte();
        float ox = data.readFloat(), oy = data.readFloat(), rad = data.readFloat();
        float vp1x = data.readFloat(), vp1y = data.readFloat();
        float vp2x = data.readFloat(), vp2y = data.readFloat();
        float vp3x = data.readFloat(), vp3y = data.readFloat();
        int lineThickness = version >= 2 ? data.readUnsignedByte() : DrawingGuide.DEFAULT_LINE_THICKNESS;
        if (lineThickness < DrawingGuide.MIN_LINE_THICKNESS || lineThickness > DrawingGuide.MAX_LINE_THICKNESS)
            throw new IOException("Invalid drawing guide line thickness");
        return new DrawingGuide.Config(
                true, types[typeOrd],
                (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0, opacity, lineThickness,
                (flags & 8) != 0, spacing, angleDeg, (flags & 16) != 0, isoAngleDeg,
                variants[variantOrd], bands, rays,
                (flags & 32) != 0, (flags & 64) != 0,
                ox, oy, rad, vp1x, vp1y, vp2x, vp2y, vp3x, vp3y);
    }
    private static ToneDocument readLayers(InputStream stream,int width,int height,boolean retain,boolean hasOpacity,boolean hasMask,boolean hasTexture,boolean hasGuide) throws IOException {
        java.util.zip.Inflater inflater=new java.util.zip.Inflater();
        try {
            InflaterInputStream compressed=new InflaterInputStream(stream,inflater);
            CRC32 crc=new CRC32();
            DataInputStream data=new DataInputStream(new java.util.zip.CheckedInputStream(compressed,crc));
            PaperTexture.Config paperTexture=PaperTexture.Config.NONE;
            DrawingGuide.Config guide=DrawingGuide.Config.NONE;
            if(hasGuide) {
                int maskFlag=data.readUnsignedByte();
                int texFlag=data.readUnsignedByte();
                if(maskFlag>1||texFlag>1) throw new IOException("Invalid guide header flags");
                hasMask=maskFlag==1;
                if(texFlag==1) {
                    int typeOrdinal=data.readUnsignedByte(), strength=data.readUnsignedByte(), scale=data.readUnsignedShort();
                    PaperTexture.Type[] types=PaperTexture.Type.values();
                    if(typeOrdinal>=types.length||strength>100||scale<PaperTexture.MIN_SCALE||scale>PaperTexture.MAX_SCALE)
                        throw new IOException("Invalid paper texture");
                    paperTexture=new PaperTexture.Config(types[typeOrdinal],strength,scale);
                }
                guide=readGuide(data);
            } else if(hasTexture) {
                int maskFlag=data.readUnsignedByte();
                if(maskFlag>1) throw new IOException("Invalid mask flag");
                hasMask=maskFlag==1;
                int typeOrdinal=data.readUnsignedByte(), strength=data.readUnsignedByte(), scale=data.readUnsignedShort();
                PaperTexture.Type[] types=PaperTexture.Type.values();
                if(typeOrdinal>=types.length||strength>100||scale<PaperTexture.MIN_SCALE||scale>PaperTexture.MAX_SCALE)
                    throw new IOException("Invalid paper texture");
                paperTexture=new PaperTexture.Config(types[typeOrdinal],strength,scale);
            }
            int count=data.readInt(),active=data.readInt();
            if(count<1||count>ToneDocument.MAX_LAYERS||active<0||active>=count) throw new IOException("Invalid layers");
            java.util.ArrayList<ToneDocument.Layer> layers=new java.util.ArrayList<>();
            for(int i=0;i<count;i++) {
                String name=data.readUTF(); int visible=data.readUnsignedByte();
                int opacity=hasOpacity?data.readUnsignedByte():100;
                if(opacity>100)throw new IOException("Invalid layer opacity");
                if(name.trim().isEmpty()||name.length()>40||visible>1) throw new IOException("Invalid layer information");
                if(retain) {
                    byte[] tones=new byte[width*height],alpha=new byte[width*height];
                    data.readFully(tones); data.readFully(alpha);
                    ToneDocument.Layer layer=new ToneDocument.Layer(name,visible==1,tones,alpha);
                    layer.opacity=opacity; layers.add(layer);
                } else consume(data,width*height*2);
            }
            ToneDocument.Layer mask=null;
            if(hasMask&&retain) {
                byte[] tones=new byte[width*height],alpha=new byte[width*height];
                data.readFully(tones); data.readFully(alpha);
                mask=new ToneDocument.Layer("Masking fluid",true,tones,alpha);
            } else if(hasMask) consume(data,width*height*2);
            long checksum=crc.getValue();
            if(new DataInputStream(compressed).readLong()!=checksum) throw new IOException("Painting checksum mismatch");
            if(compressed.read()!=-1) throw new IOException("Extra painting data");
            return retain?new ToneDocument(width,height,layers,active,mask,paperTexture,guide):null;
        } finally { inflater.end(); }
    }
    static void write(OutputStream stream, int width, int height, byte[] tones) throws IOException {
        ToneDocument.validateSize(width, height);
        if (tones.length != width * height) throw new IOException("Wrong tone count");
        DataOutputStream header = new DataOutputStream(stream);
        CRC32 crc = new CRC32(); crc.update(tones);
        header.writeInt(MAGIC); header.writeInt(width); header.writeInt(height); header.writeLong(crc.getValue());
        java.util.zip.Deflater deflater=new java.util.zip.Deflater();
        try {
            DeflaterOutputStream compressed = new DeflaterOutputStream(stream,deflater);
            compressed.write(tones); compressed.finish(); compressed.flush();
        } finally {deflater.end();}
    }
    static ToneDocument read(InputStream stream) throws IOException { return read(stream,true,0,0); }
    static void validate(InputStream stream,int width,int height) throws IOException { read(stream,false,width,height); }
    private static void consume(DataInputStream input,int count) throws IOException {
        byte[] buffer=new byte[Math.min(count,8192)];
        while(count>0) { int chunk=Math.min(count,buffer.length); input.readFully(buffer,0,chunk); count-=chunk; }
    }
    private static ToneDocument read(InputStream stream,boolean retain,int expectedWidth,int expectedHeight) throws IOException {
        DataInputStream header = new DataInputStream(stream);
        int magic=header.readInt();
        if (magic != MAGIC && magic != LAYER_MAGIC && magic != OPACITY_MAGIC && magic != MASK_MAGIC && magic != TEXTURE_MAGIC && magic != GUIDE_MAGIC) throw new IOException("Unknown painting format");
        int width = header.readInt(), height = header.readInt();
        try { ToneDocument.validateSize(width, height); }
        catch (IllegalArgumentException invalid) { throw new IOException("Invalid painting dimensions", invalid); }
        if(expectedWidth!=0&&(width!=expectedWidth||height!=expectedHeight)) throw new IOException("Page size mismatch");
        if(magic==LAYER_MAGIC || magic==OPACITY_MAGIC || magic==MASK_MAGIC || magic==TEXTURE_MAGIC || magic==GUIDE_MAGIC)
            return readLayers(stream,width,height,retain,magic!=LAYER_MAGIC,magic==MASK_MAGIC,magic==TEXTURE_MAGIC,magic==GUIDE_MAGIC);
        long checksum=header.readLong();
        byte[] tones = retain?new byte[width * height]:null;
        CRC32 crc = new CRC32();
        java.util.zip.Inflater inflater=new java.util.zip.Inflater();
        try {
            DataInputStream compressed = new DataInputStream(new java.util.zip.CheckedInputStream(new InflaterInputStream(stream,inflater),crc));
            if(retain) compressed.readFully(tones); else consume(compressed,width*height);
            if (compressed.read() != -1) throw new IOException("Extra painting data");
        } finally {inflater.end();}
        if (crc.getValue() != checksum) throw new IOException("Painting checksum mismatch");
        if(!retain) return null;
        byte[] alpha=new byte[width*height]; java.util.Arrays.fill(alpha,(byte)255);
        java.util.ArrayList<ToneDocument.Layer> layers=new java.util.ArrayList<>();
        layers.add(new ToneDocument.Layer("Layer 1",true,tones,alpha));
        return new ToneDocument(width,height,layers,0);
    }
    private DocumentCodec() {}
}
