package com.ankh.client.render;

import com.ankh.AnkhResurrection;
import com.ankh.entity.LampEntity;
import com.ankh.entity.ResurrectionZombieEntity;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

public class LampEntityRenderer extends EntityRenderer<LampEntity, LampRenderState> {

    private static final Identifier TEXTURE = AnkhResurrection.id("textures/entity/lamp_post.png");

    public LampEntityRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
    }

    @Override
    public LampRenderState createRenderState() {
        return new LampRenderState();
    }

    @Override
    public boolean shouldRender(LampEntity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        return true;
    }

    @Override
    public void updateRenderState(LampEntity entity, LampRenderState state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);
        state.hasZombie = false;
        BlockPos lampBlock = entity.getBlockPos();
        Vec3d lampPos = entity.getLerpedPos(tickDelta);
        Box box = new Box(lampBlock).expand(48.0);
        for (ResurrectionZombieEntity z :
                entity.getEntityWorld().getEntitiesByClass(ResurrectionZombieEntity.class, box, e -> true)) {
            if (z.isLeashBroken()) continue;
            BlockPos zl = z.getLampPos().orElse(null);
            if (zl != null && zl.equals(lampBlock)) {
                Vec3d zp = z.getLerpedPos(tickDelta);
                state.hasZombie = true;
                state.zx = (float) (zp.x - lampPos.x);
                state.zy = (float) (zp.y - lampPos.y);
                state.zz = (float) (zp.z - lampPos.z);
                break;
            }
        }
    }

    @Override
    public void render(LampRenderState state, MatrixStack matrices,
                       OrderedRenderCommandQueue queue, CameraRenderState camera) {
        final int fullBright = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        final int overlay = OverlayTexture.DEFAULT_UV;
        final float[] pos = LampMeshData.POS;
        final int[] tri = LampMeshData.TRI;
        final float[] uv = LampMeshData.UV;

        queue.submitCustom(matrices, RenderLayer.getEntityCutoutNoCull(TEXTURE), (entry, vc) -> {
            for (int t = 0; t < LampMeshData.TRIANGLES; t++) {
                int ia = tri[t * 3];
                int ib = tri[t * 3 + 1];
                int ic = tri[t * 3 + 2];
                emit(vc, entry, pos, uv, ia, t * 3,     fullBright, overlay);
                emit(vc, entry, pos, uv, ib, t * 3 + 1, fullBright, overlay);
                emit(vc, entry, pos, uv, ic, t * 3 + 2, fullBright, overlay);
                emit(vc, entry, pos, uv, ic, t * 3 + 2, fullBright, overlay);
            }
        });

        if (state.hasZombie) {
            try {
                renderRope(state, matrices, queue, fullBright);
            } catch (Throwable ignored) {
            }
        }

        super.render(state, matrices, queue, camera);
    }

    private void renderRope(LampRenderState state, MatrixStack matrices,
                            OrderedRenderCommandQueue queue, int light) {
        final float knotY = 1.5f;
        final float poleR = 0.065f;

        float dx = state.zx;
        float dy = (state.zy + 1.3f) - knotY;
        float dz = state.zz;

        float a0 = (float) Math.atan2(dz, dx);
        float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float slack = Math.max(0.0f, 11.0f - dist);
        float sag = Math.min(slack * 0.38f, 2.0f);

        final float turns = 6.5f;
        final float coilPitch = 0.075f;
        final float bandHeight = turns * coilPitch;
        final float wrapTop = bandHeight * 0.5f;
        final float wrapBot = -bandHeight * 0.5f;

        List<float[]> path = new ArrayList<>();
        int wrapSteps = (int) (turns * 20);
        for (int k = 0; k <= wrapSteps; k++) {
            float t = k / (float) wrapSteps;
            float ang = a0 + (float) Math.PI + turns * 2.0f * (float) Math.PI * t;
            float x = poleR * (float) Math.cos(ang);
            float z = poleR * (float) Math.sin(ang);
            float y = wrapTop + (wrapBot - wrapTop) * t;
            path.add(new float[]{x, y, z});
        }

        int last = path.size() - 1;
        float sx0 = path.get(last)[0];
        float sy0 = path.get(last)[1];
        float sz0 = path.get(last)[2];
        int ropeSteps = 32;
        for (int k = 1; k <= ropeSteps; k++) {
            float f = k / (float) ropeSteps;
            float x = sx0 + (dx - sx0) * f;
            float z = sz0 + (dz - sz0) * f;
            float base = sy0 + (dy - sy0) * f;
            float droop = sag * 4.0f * f * (1.0f - f);
            float floorY = -knotY + state.zy * f + 0.04f;
            float y = Math.max(base - droop, floorY);
            path.add(new float[]{x, y, z});
        }

        matrices.push();
        matrices.translate(0.0, knotY, 0.0);
        queue.submitCustom(matrices, RenderLayer.getEntityCutoutNoCull(TEXTURE), (entry, vc) -> {
            emitRope(vc, entry, path);
        });
        matrices.pop();
    }

    private static final int ROPE_R = 40, ROPE_G = 180, ROPE_B = 195;
    private static final int ROPE_R2 = 90, ROPE_G2 = 225, ROPE_B2 = 235;
    private static final float ROPE_U = 0.170f, ROPE_V = 0.463f;

    private static void emitRope(VertexConsumer vc, MatrixStack.Entry entry, List<float[]> path) {
        final int overlay = OverlayTexture.DEFAULT_UV;
        final int fullBright = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        final float r = 0.035f;
        int n = path.size();
        if (n < 2) return;

        float[][][] rings = new float[n][4][3];
        float px = 1f, py = 0f, pz = 0f;
        for (int i = 0; i < n; i++) {
            float[] a = path.get(Math.max(0, i - 1));
            float[] b = path.get(Math.min(n - 1, i + 1));
            float tx = b[0] - a[0], ty = b[1] - a[1], tz = b[2] - a[2];
            float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tl < 1.0e-5f) { tx = 0; ty = 1; tz = 0; tl = 1; }
            tx /= tl; ty /= tl; tz /= tl;
            float dot = px * tx + py * ty + pz * tz;
            float sx = px - dot * tx, sy = py - dot * ty, sz = pz - dot * tz;
            float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl < 1.0e-4f) { sx = 1; sy = 0; sz = 0; sl = 1; }
            sx /= sl; sy /= sl; sz /= sl;
            px = sx; py = sy; pz = sz;
            float ux = ty * sz - tz * sy;
            float uy = tz * sx - tx * sz;
            float uz = tx * sy - ty * sx;
            float[] c = path.get(i);
            rings[i][0] = new float[]{c[0] + sx * r, c[1] + sy * r, c[2] + sz * r};
            rings[i][1] = new float[]{c[0] + ux * r, c[1] + uy * r, c[2] + uz * r};
            rings[i][2] = new float[]{c[0] - sx * r, c[1] - sy * r, c[2] - sz * r};
            rings[i][3] = new float[]{c[0] - ux * r, c[1] - uy * r, c[2] - uz * r};
        }

        for (int i = 0; i < n - 1; i++) {
            float[][] a = rings[i];
            float[][] b = rings[i + 1];
            boolean lightBand = ((i / 3) % 2) == 0;
            int cr = lightBand ? ROPE_R2 : ROPE_R;
            int cg = lightBand ? ROPE_G2 : ROPE_G;
            int cb = lightBand ? ROPE_B2 : ROPE_B;
            for (int fc = 0; fc < 4; fc++) {
                int g = (fc + 1) % 4;
                float[] a0 = a[fc], a1 = a[g], b1 = b[g], b0 = b[fc];
                ropeVertex(vc, entry, a0, cr, cg, cb, fullBright, overlay);
                ropeVertex(vc, entry, a1, cr, cg, cb, fullBright, overlay);
                ropeVertex(vc, entry, b1, cr, cg, cb, fullBright, overlay);
                ropeVertex(vc, entry, b0, cr, cg, cb, fullBright, overlay);
            }
        }
    }

    private static void ropeVertex(VertexConsumer vc, MatrixStack.Entry entry, float[] p,
                                   int cr, int cg, int cb, int light, int overlay) {
        vc.vertex(entry, p[0], p[1], p[2])
                .color(cr, cg, cb, 255)
                .texture(ROPE_U, ROPE_V)
                .overlay(overlay)
                .light(light)
                .normal(entry, 0.0f, 1.0f, 0.0f);
    }

    private static void emit(VertexConsumer vc, MatrixStack.Entry entry, float[] pos, float[] uv,
                             int posIdx, int uvCorner, int light, int overlay) {
        float x = pos[posIdx * 3];
        float y = pos[posIdx * 3 + 1];
        float z = pos[posIdx * 3 + 2];
        float u = uv[uvCorner * 2];
        float v = uv[uvCorner * 2 + 1];
        vc.vertex(entry, x, y, z)
                .color(255, 255, 255, 255)
                .texture(u, v)
                .overlay(overlay)
                .light(light)
                .normal(entry, 0.0f, 1.0f, 0.0f);
    }
}
