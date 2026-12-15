package me.jellysquid.mods.sodium.client.render.chunk.backends.multidraw;

import static net.lax1dude.eaglercraft.opengl.RealOpenGLEnums.GL_ARRAY_BUFFER;
import static net.lax1dude.eaglercraft.internal.PlatformOpenGL._wglBufferData;
import static net.lax1dude.eaglercraft.opengl.RealOpenGLEnums.GL_ELEMENT_ARRAY_BUFFER;
import static net.lax1dude.eaglercraft.opengl.RealOpenGLEnums.GL_MODELVIEW;
import static net.lax1dude.eaglercraft.opengl.RealOpenGLEnums.GL_STATIC_DRAW;
import static net.lax1dude.eaglercraft.opengl.RealOpenGLEnums.GL_STREAM_DRAW;
import static net.lax1dude.eaglercraft.opengl.RealOpenGLEnums.GL_TEXTURE;
import static net.lax1dude.eaglercraft.opengl.RealOpenGLEnums.GL_TEXTURE0;
import static net.lax1dude.eaglercraft.opengl.RealOpenGLEnums.GL_TEXTURE1;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.GlStateManager;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import me.jellysquid.mods.sodium.client.gl.arena.GlBufferSegment;
import me.jellysquid.mods.sodium.client.render.chunk.ChunkRenderContainer;
import me.jellysquid.mods.sodium.client.render.chunk.format.DefaultModelVertexFormats;
import me.jellysquid.mods.sodium.client.render.chunk.format.hfp.HFPModelVertexType;
import me.jellysquid.mods.sodium.client.render.chunk.region.ChunkRegion;
import me.jellysquid.mods.sodium.client.render.chunk.region.ChunkRegionManager;
import net.lax1dude.eaglercraft.EagRuntime;
import net.lax1dude.eaglercraft.internal.IBufferGL;
import net.lax1dude.eaglercraft.internal.IVertexArrayGL;
import net.lax1dude.eaglercraft.internal.PlatformSIMD;
import net.lax1dude.eaglercraft.internal.buffer.ByteBuffer;
import net.lax1dude.eaglercraft.internal.buffer.IntBuffer;
import net.lax1dude.eaglercraft.opengl.EaglercraftGPU;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.chunk.ChunkRender;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;

public class MultidrawChunkRenderBackend {
    private static final HFPModelVertexType VERTEX_FORMAT = DefaultModelVertexFormats.MODEL_VERTEX_HFP;
    private static final int VERTEX_STRIDE = VERTEX_FORMAT.getCustomVertexFormat().getStride();
    private static final int INDEX_GROWTH_VERTICES = 1 << 16;
    private static final float MODEL_ORIGIN = 8.0F;
    private static final float MODEL_SCALE = VERTEX_FORMAT.getModelScale();
    private static final float INV_MODEL_SCALE = 1.0F / MODEL_SCALE;

    private final ChunkRegionManager<MultidrawGraphicsState> bufferManager;

    private final ObjectArrayList<ChunkRegion<MultidrawGraphicsState>>[] cachedBatches;
    private final int[] cachedRenderListRevisions;
    private final int[] cachedGeometryRevisions;
    private final int[] cachedRenderCounts;
    private final ChunkRender[] cachedFirstRenders;
    private final ChunkRender[] cachedLastRenders;

    private final float[] regionTransformMat = new float[16];
    private final float[] simdRegionPosOut = new float[4];

    private final IBufferGL uploadBuffer;
    private final IBufferGL indexBuffer;
    private final IVertexArrayGL indexBufferUploadVertexArray;
    private int indexVertexCapacity;

    private boolean needsRegionCleanup;
    private int geometryRevision;

    @SuppressWarnings("unchecked")
    public MultidrawChunkRenderBackend() {
        this.bufferManager = new ChunkRegionManager<>();
        this.uploadBuffer = EaglercraftGPU.createGLArrayBuffer();
        this.indexBuffer = EaglercraftGPU.createGLElementArrayBuffer();
        this.indexBufferUploadVertexArray = EaglercraftGPU.createGLVertexArray();
        int layerCount = BlockRenderLayer._VALUES.length;
        this.cachedBatches = new ObjectArrayList[layerCount];
        this.cachedRenderListRevisions = new int[layerCount];
        this.cachedGeometryRevisions = new int[layerCount];
        this.cachedRenderCounts = new int[layerCount];
        this.cachedFirstRenders = new ChunkRender[layerCount];
        this.cachedLastRenders = new ChunkRender[layerCount];
        for (int i = 0; i < layerCount; ++i) {
            this.cachedBatches[i] = new ObjectArrayList<>();
            this.cachedRenderListRevisions[i] = Integer.MIN_VALUE;
            this.cachedGeometryRevisions[i] = Integer.MIN_VALUE;
            this.cachedRenderCounts[i] = -1;
        }

        // Column-major SIMD dönüşüm matrisi: (relPos - MODEL_ORIGIN) * INV_MODEL_SCALE
        this.regionTransformMat[0] = INV_MODEL_SCALE;
        this.regionTransformMat[5] = INV_MODEL_SCALE;
        this.regionTransformMat[10] = INV_MODEL_SCALE;
        this.regionTransformMat[12] = -MODEL_ORIGIN * INV_MODEL_SCALE;
        this.regionTransformMat[13] = -MODEL_ORIGIN * INV_MODEL_SCALE;
        this.regionTransformMat[14] = -MODEL_ORIGIN * INV_MODEL_SCALE;
        this.regionTransformMat[15] = 1.0F;
    }

    public MultidrawGraphicsState upload(ChunkRenderContainer render, BufferBuilder builder, MultidrawGraphicsState graphics) {
        if (graphics != null) {
            this.deleteGraphicsState(graphics);
        }

        int sourceVertices = builder.getVertexCount();
        if (sourceVertices <= 0) {
            builder.reset();
            return null;
        }
        if (!builder.isDirectChunkHfp() || builder.getDrawMode() != 7 || (sourceVertices & 3) != 0) {
            builder.reset();
            throw new IllegalStateException("Regional terrain upload requires direct 20-byte HFP quads");
        }

        int indexCount = sourceVertices + (sourceVertices >> 1);
        int uploadBytes = sourceVertices * VERTEX_STRIDE;
        ByteBuffer src = builder.getByteBuffer();
        src.position(0);
        src.limit(uploadBytes);

        EaglercraftGPU.bindGLArrayBuffer(this.uploadBuffer);
        _wglBufferData(GL_ARRAY_BUFFER, src, GL_STREAM_DRAW);

        BlockPos pos = render.getPosition();
        ChunkRegion<MultidrawGraphicsState> region = this.bufferManager.getOrCreateRegion(pos.getX() >> 4,
                pos.getY() >> 4, pos.getZ() >> 4);
        GlBufferSegment segment = region.getBufferArena().uploadBuffer(this.uploadBuffer, 0, uploadBytes);
        int baseVertex = segment.getStart() / VERTEX_STRIDE;
        this.ensureIndexBufferCapacity(baseVertex + sourceVertices);
        region.setIndexBuffer(this.indexBuffer);
        builder.reset();
        ++this.geometryRevision;

        return new MultidrawGraphicsState(region, segment, (baseVertex >> 2) * 24, indexCount);
    }

    private void ensureIndexBufferCapacity(int requiredVertices) {
        if (requiredVertices <= this.indexVertexCapacity) {
            return;
        }

        int vertexCapacity = (requiredVertices + INDEX_GROWTH_VERTICES - 1)
                & -INDEX_GROWTH_VERTICES;
        ByteBuffer indices = EagRuntime.allocateByteBuffer(vertexCapacity * 6);
        try {
            IntBuffer intIndices = indices.asIntBuffer();
            for (int vertex = 0; vertex < vertexCapacity; vertex += 4) {
                intIndices.put(vertex);
                intIndices.put(vertex + 1);
                intIndices.put(vertex + 2);
                intIndices.put(vertex);
                intIndices.put(vertex + 2);
                intIndices.put(vertex + 3);
            }
            indices.position(0);
            indices.limit(vertexCapacity * 6);

            EaglercraftGPU.bindGLVertexArray(this.indexBufferUploadVertexArray);
            EaglercraftGPU.bindVAOGLElementArrayBuffer(this.indexBuffer);
            _wglBufferData(GL_ELEMENT_ARRAY_BUFFER, indices, GL_STATIC_DRAW);
            this.indexVertexCapacity = vertexCapacity;
        } finally {
            EagRuntime.freeByteBuffer(indices);
        }
    }

    public void render(List<ChunkRender> renders, BlockRenderLayer layer, double viewX, double viewY, double viewZ,
                       int renderListRevision) {
        if (this.needsRegionCleanup) {
            this.bufferManager.cleanup();
            this.needsRegionCleanup = false;
        }

        int layerIndex = layer.ordinal();
        ObjectArrayList<ChunkRegion<MultidrawGraphicsState>> batches = this.cachedBatches[layerIndex];

        int renderCount = renders.size();
        ChunkRender firstRender = renderCount > 0 ? renders.get(0) : null;
        ChunkRender lastRender = renderCount > 0 ? renders.get(renderCount - 1) : null;

        if (this.cachedRenderListRevisions[layerIndex] != renderListRevision
                || this.cachedGeometryRevisions[layerIndex] != this.geometryRevision
                || this.cachedRenderCounts[layerIndex] != renderCount
                || this.cachedFirstRenders[layerIndex] != firstRender
                || this.cachedLastRenders[layerIndex] != lastRender) {
            this.setupDrawBatches(renders, layer, batches);
            this.cachedRenderListRevisions[layerIndex] = renderListRevision;
            this.cachedGeometryRevisions[layerIndex] = this.geometryRevision;
            this.cachedRenderCounts[layerIndex] = renderCount;
            this.cachedFirstRenders[layerIndex] = firstRender;
            this.cachedLastRenders[layerIndex] = lastRender;
        }

        int batchCount = batches.size();
        if (batchCount == 0) {
            return;
        }

        this.begin();

        try {
            GlStateManager.pushMatrix();
            GlStateManager.scalef(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);

            float prevX = 0.0F;
            float prevY = 0.0F;
            float prevZ = 0.0F;

            if (PlatformSIMD.isSupported()) {
                float[] mat = this.regionTransformMat;
                float[] out = this.simdRegionPosOut;
                for (int i = 0; i < batchCount; ++i) {
                    ChunkRegion<MultidrawGraphicsState> region = batches.get(i);
                    ChunkDrawCallBatcher batch = region.getDrawBatcher(layer);
                    int drawCount = batch.getCount();
                    if (drawCount <= 0) {
                        continue;
                    }

                    float relX = (float) ((double) region.getOriginX() - viewX);
                    float relY = (float) ((double) region.getOriginY() - viewY);
                    float relZ = (float) ((double) region.getOriginZ() - viewZ);
                    PlatformSIMD.transformVec4(mat, relX, relY, relZ, 1.0F, out);

                    float curX = out[0];
                    float curY = out[1];
                    float curZ = out[2];
                    GlStateManager.translatef(curX - prevX, curY - prevY, curZ - prevZ);
                    prevX = curX;
                    prevY = curY;
                    prevZ = curZ;

                    EaglercraftGPU.drawChunkRegion(region.getBufferArena().getVertexArray(), batch.getFirstsBuffer(),
                            batch.getCountsBuffer(), drawCount);
                }
            } else {
                for (int i = 0; i < batchCount; ++i) {
                    ChunkRegion<MultidrawGraphicsState> region = batches.get(i);
                    ChunkDrawCallBatcher batch = region.getDrawBatcher(layer);
                    int drawCount = batch.getCount();
                    if (drawCount <= 0) {
                        continue;
                    }

                    float curX = ((float) ((double) region.getOriginX() - viewX) - MODEL_ORIGIN) * INV_MODEL_SCALE;
                    float curY = ((float) ((double) region.getOriginY() - viewY) - MODEL_ORIGIN) * INV_MODEL_SCALE;
                    float curZ = ((float) ((double) region.getOriginZ() - viewZ) - MODEL_ORIGIN) * INV_MODEL_SCALE;

                    GlStateManager.translatef(curX - prevX, curY - prevY, curZ - prevZ);
                    prevX = curX;
                    prevY = curY;
                    prevZ = curZ;

                    EaglercraftGPU.drawChunkRegion(region.getBufferArena().getVertexArray(), batch.getFirstsBuffer(),
                            batch.getCountsBuffer(), drawCount);
                }
            }

            GlStateManager.popMatrix();
        } finally {
            this.end();
        }
    }

    private void begin() {
        GlStateManager.activeTexture(GL_TEXTURE0);
        GlStateManager.matrixMode(GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.scalef(VERTEX_FORMAT.getTextureScale(), VERTEX_FORMAT.getTextureScale(), 1.0F);

        GlStateManager.activeTexture(GL_TEXTURE1);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();

        GlStateManager.activeTexture(GL_TEXTURE0);
        GlStateManager.matrixMode(GL_MODELVIEW);
    }

    private void end() {
        GlStateManager.activeTexture(GL_TEXTURE1);
        GlStateManager.matrixMode(GL_TEXTURE);
        GlStateManager.popMatrix();

        GlStateManager.activeTexture(GL_TEXTURE0);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL_MODELVIEW);
    }

    private void setupDrawBatches(List<ChunkRender> renders, BlockRenderLayer layer,
                                  ObjectArrayList<ChunkRegion<MultidrawGraphicsState>> batches) {
        batches.clear();

        for (int i = 0, len = renders.size(); i < len; ++i) {
            ChunkRender chunkRender = renders.get(i);
            if (chunkRender.getCompiledChunk().isLayerEmpty(layer)) {
                continue;
            }

            ChunkRenderContainer render = (ChunkRenderContainer) chunkRender;
            MultidrawGraphicsState state = render.getGraphicsState(layer);
            if (state == null) {
                continue;
            }

            ChunkRegion<MultidrawGraphicsState> region = state.getRegion();
            ChunkDrawCallBatcher batch = region.getDrawBatcher(layer);

            if (!batch.isBuilding()) {
                batch.begin();
                batches.add(region);
            }

            batch.addIndirectDrawCall(state.getElementOffset(), state.getElementCount(), 0, 1);
        }

        for (int i = 0, len = batches.size(); i < len; ++i) {
            batches.get(i).getDrawBatcher(layer).end();
        }
    }

    public void deleteGraphicsState(MultidrawGraphicsState state) {
        state.delete();
        this.needsRegionCleanup = true;
        ++this.geometryRevision;
    }

    public void clear() {
        this.bufferManager.delete();
        for (int i = 0; i < this.cachedBatches.length; ++i) {
            this.cachedBatches[i].clear();
            this.cachedRenderListRevisions[i] = Integer.MIN_VALUE;
            this.cachedGeometryRevisions[i] = Integer.MIN_VALUE;
            this.cachedRenderCounts[i] = -1;
            this.cachedFirstRenders[i] = null;
            this.cachedLastRenders[i] = null;
        }
        this.needsRegionCleanup = false;
        ++this.geometryRevision;
    }

    public void delete() {
        this.clear();
        EaglercraftGPU.destroyGLArrayBuffer(this.uploadBuffer);
        EaglercraftGPU.destroyGLVertexArray(this.indexBufferUploadVertexArray);
        EaglercraftGPU.destroyGLElementArrayBuffer(this.indexBuffer);
    }

    public static boolean isSupported() {
        return EaglercraftGPU.checkMultiDrawCapable();
    }

    public List<String> getDebugStrings() {
        List<String> list = new ArrayList<>();
        list.add(String.format("Active Buffers: %s", this.bufferManager.getAllocatedRegionCount()));
        list.add("Submission Mode: Multi Draw");

        return list;
    }
}