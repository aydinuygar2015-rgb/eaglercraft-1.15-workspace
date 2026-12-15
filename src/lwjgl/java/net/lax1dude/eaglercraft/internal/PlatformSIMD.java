package net.lax1dude.eaglercraft.internal;

import org.teavm.interop.Address;
import org.teavm.interop.V128;

public final class PlatformSIMD {

    private PlatformSIMD() {
    }

    public static boolean isSupported() {
        return true;
    }

    // 4x4 Column-Major Matris Çarpımı (Tek seferde 4 float satırını paralel çarpar)
    public static void mulMat4(float[] a, float[] b, float[] out) {
        V128 col0 = V128.constF32x4(a[0], a[1], a[2], a[3]);
        V128 col1 = V128.constF32x4(a[4], a[5], a[6], a[7]);
        V128 col2 = V128.constF32x4(a[8], a[9], a[10], a[11]);
        V128 col3 = V128.constF32x4(a[12], a[13], a[14], a[15]);

        for (int j = 0; j < 4; j++) {
            int offset = j * 4;
            V128 res = col0.mulF32x4(V128.splatF32x4(b[offset]))
                    .addF32x4(col1.mulF32x4(V128.splatF32x4(b[offset + 1])))
                    .addF32x4(col2.mulF32x4(V128.splatF32x4(b[offset + 2])))
                    .addF32x4(col3.mulF32x4(V128.splatF32x4(b[offset + 3])));

            out[offset] = res.extractLaneF32x4(0);
            out[offset + 1] = res.extractLaneF32x4(1);
            out[offset + 2] = res.extractLaneF32x4(2);
            out[offset + 3] = res.extractLaneF32x4(3);
        }
    }

    // 4x4 Matris ile 4D Vektör (x, y, z, w) Dönüşümü
    public static void transformVec4(float[] mat, float x, float y, float z, float w, float[] out) {
        V128 res = V128.constF32x4(mat[0], mat[1], mat[2], mat[3]).mulF32x4(V128.splatF32x4(x))
                .addF32x4(V128.constF32x4(mat[4], mat[5], mat[6], mat[7]).mulF32x4(V128.splatF32x4(y)))
                .addF32x4(V128.constF32x4(mat[8], mat[9], mat[10], mat[11]).mulF32x4(V128.splatF32x4(z)))
                .addF32x4(V128.constF32x4(mat[12], mat[13], mat[14], mat[15]).mulF32x4(V128.splatF32x4(w)));

        out[0] = res.extractLaneF32x4(0);
        out[1] = res.extractLaneF32x4(1);
        out[2] = res.extractLaneF32x4(2);
        out[3] = res.extractLaneF32x4(3);
    }

    // Doğrusal Bellekte (BufferBuilder / Direct Buffer) 16 Byte Hızlı Kopyalama
    public static void copyMemory16(Address src, Address dst, int vectorCount) {
        for (int i = 0; i < vectorCount; i++) {
            int byteOffset = i << 4;
            V128.store(dst.add(byteOffset), V128.load(src.add(byteOffset)));
        }
    }

    // Byte Dizilerini 16-Byte V128 Bloklarıyla Kopyalama
    public static void copyBytes(byte[] src, int srcOffset, byte[] dst, int dstOffset, int length) {
        Address srcAddr = Address.ofData(src).add(srcOffset);
        Address dstAddr = Address.ofData(dst).add(dstOffset);
        int vecCount = length >> 4;
        for (int i = 0; i < vecCount; i++) {
            int off = i << 4;
            V128.store(dstAddr.add(off), V128.load(srcAddr.add(off)));
        }
        int remStart = vecCount << 4;
        for (int i = remStart; i < length; i++) {
            dst[dstOffset + i] = src[srcOffset + i];
        }
    }

    // Int Dizilerini (Vertex Veri Blokları) Tek Seferde 4 Int (16 Byte) Kopyalama
    public static void copyInts(int[] src, int srcOffset, int[] dst, int dstOffset, int length) {
        Address srcAddr = Address.ofData(src).add(srcOffset << 2);
        Address dstAddr = Address.ofData(dst).add(dstOffset << 2);
        int vecCount = length >> 2;
        for (int i = 0; i < vecCount; i++) {
            int off = i << 4;
            V128.store(dstAddr.add(off), V128.load(srcAddr.add(off)));
        }
        int remStart = vecCount << 2;
        for (int i = remStart; i < length; i++) {
            dst[dstOffset + i] = src[srcOffset + i];
        }
    }

    // Int Dizilerini Tek Komutla Doldurma
    public static void fillInts(int[] dst, int offset, int length, int value) {
        Address dstAddr = Address.ofData(dst).add(offset << 2);
        V128 splat = V128.splatI32x4(value);
        int vecCount = length >> 2;
        for (int i = 0; i < vecCount; i++) {
            V128.store(dstAddr.add(i << 4), splat);
        }
        int remStart = vecCount << 2;
        for (int i = remStart; i < length; i++) {
            dst[offset + i] = value;
        }
    }

    // Byte Dizilerini Tek Komutla Doldurma
    public static void fillBytes(byte[] dst, int offset, int length, byte value) {
        Address dstAddr = Address.ofData(dst).add(offset);
        V128 splat = V128.splatI8x16(value);
        int vecCount = length >> 4;
        for (int i = 0; i < vecCount; i++) {
            V128.store(dstAddr.add(i << 4), splat);
        }
        int remStart = vecCount << 4;
        for (int i = remStart; i < length; i++) {
            dst[offset + i] = value;
        }
    }

    // Bir Quad'ın 4 Köşesinin (X, Y, Z) Chunk Ofsetini Tek Seferde Paralel Hesaplama
    public static void transformQuadPositionsHfp(
            float x0, float x1, float x2, float x3,
            float y0, float y1, float y2, float y3,
            float z0, float z1, float z2, float z3,
            float offX, float offY, float offZ,
            float[] outPos12) {
        V128 vx = V128.constF32x4(x0, x1, x2, x3).addF32x4(V128.splatF32x4(offX));
        V128 vy = V128.constF32x4(y0, y1, y2, y3).addF32x4(V128.splatF32x4(offY));
        V128 vz = V128.constF32x4(z0, z1, z2, z3).addF32x4(V128.splatF32x4(offZ));

        outPos12[0] = vx.extractLaneF32x4(0);
        outPos12[1] = vx.extractLaneF32x4(1);
        outPos12[2] = vx.extractLaneF32x4(2);
        outPos12[3] = vx.extractLaneF32x4(3);

        outPos12[4] = vy.extractLaneF32x4(0);
        outPos12[5] = vy.extractLaneF32x4(1);
        outPos12[6] = vy.extractLaneF32x4(2);
        outPos12[7] = vy.extractLaneF32x4(3);

        outPos12[8] = vz.extractLaneF32x4(0);
        outPos12[9] = vz.extractLaneF32x4(1);
        outPos12[10] = vz.extractLaneF32x4(2);
        outPos12[11] = vz.extractLaneF32x4(3);
    }

    // Şeffaf Quad Sıralaması (Su / Cam) İçin Merkez Mesafesini Tek Vektörde Hesaplama
    public static float quadCenterDistanceSq(
            float x0, float x1, float x2, float x3,
            float y0, float y1, float y2, float y3,
            float z0, float z1, float z2, float z3,
            float centerX, float centerY, float centerZ) {
        float avgX = (x0 + x1 + x2 + x3) * 0.25F;
        float avgY = (y0 + y1 + y2 + y3) * 0.25F;
        float avgZ = (z0 + z1 + z2 + z3) * 0.25F;

        V128 diff = V128.constF32x4(avgX, avgY, avgZ, 0.0F)
                .subF32x4(V128.constF32x4(centerX, centerY, centerZ, 0.0F));
        V128 sq = diff.mulF32x4(diff);
        return sq.extractLaneF32x4(0) + sq.extractLaneF32x4(1) + sq.extractLaneF32x4(2);
    }

    // Chunk Index Buffer (0,1,2, 0,2,3) 12 İndeks (48 Byte) Birden Üretme
    public static void generateQuadIndices(Address dst, int vertexCapacity) {
        V128 base0 = V128.constI32x4(0, 1, 2, 0);
        V128 base1 = V128.constI32x4(2, 3, 4, 5);
        V128 base2 = V128.constI32x4(6, 4, 6, 7);
        V128 step = V128.splatI32x4(8);

        int byteOffset = 0;
        for (int v = 0; v < vertexCapacity; v += 8) {
            V128.store(dst.add(byteOffset), base0);
            V128.store(dst.add(byteOffset + 16), base1);
            V128.store(dst.add(byteOffset + 32), base2);
            base0 = base0.addI32x4(step);
            base1 = base1.addI32x4(step);
            base2 = base2.addI32x4(step);
            byteOffset += 48;
        }
    }
}