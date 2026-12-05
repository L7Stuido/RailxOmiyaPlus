package com.omiyaplus.railx.lod;

import com.omiyaplus.railx.switches.client.BladeMesh;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import java.util.ArrayList;
import java.util.List;

/** Six faces fitted to the installed partial, retaining its atlas sprites and UV islands. */
final class TrackLodModel extends BakedModelWrapper<BakedModel> {
    private final List<BakedQuad> faces;

    private TrackLodModel(BakedModel original, List<BakedQuad> faces) {
        super(original);
        this.faces = List.copyOf(faces);
    }

    static BakedModel simplify(BakedModel original) {
        var quads = BladeMesh.quads(original, null);
        if (quads.size() <= 6) return original;
        float[] min = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        float[] max = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        BakedQuad[] sample = new BakedQuad[6];
        double[] largest = new double[6];
        for (var quad : quads) {
            int[] data = quad.getVertices();
            int stride = data.length / 4;
            double[] area = new double[3];
            for (int i = 0; i < 4; i++) {
                int next = ((i + 1) % 4) * stride;
                for (int axis = 0; axis < 3; axis++) {
                    float v = Float.intBitsToFloat(data[i * stride + axis]);
                    if (!Float.isFinite(v)) return original;
                    min[axis] = Math.min(min[axis], v);
                    max[axis] = Math.max(max[axis], v);
                    int a = (axis + 1) % 3, b = (axis + 2) % 3;
                    area[axis] += (double)Float.intBitsToFloat(data[i*stride+a]) * Float.intBitsToFloat(data[next+b])
                                - (double)Float.intBitsToFloat(data[i*stride+b]) * Float.intBitsToFloat(data[next+a]);
                }
            }
            Direction normal = Direction.getNearest(area[0], area[1], area[2]);
            double projectedArea = Math.abs(area[normal.getAxis().ordinal()]);
            if (projectedArea > largest[normal.ordinal()]) {
                largest[normal.ordinal()] = projectedArea;
                sample[normal.ordinal()] = quad;
            }
        }
        // Open ribbons, crossing assemblies and decorative partials can have special silhouettes.
        for (var q : sample) if (q == null) return original;
        var result = new ArrayList<BakedQuad>(6);
        for (Direction side : Direction.values()) {
            BakedQuad q = sample[side.ordinal()];
            int[] data = q.getVertices().clone();
            int stride = data.length / 4, axis = side.getAxis().ordinal();
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            // Pick source vertices by their positions on the face to preserve UV orientation.
            float[] lo = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
            float[] hi = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
            for (int j=0; j<4; j++) for (int k=0; k<2; k++) {
                float value = Float.intBitsToFloat(q.getVertices()[j*stride+(k==0?u:v)]);
                lo[k] = Math.min(lo[k], value); hi[k] = Math.max(hi[k], value);
            }
            for (int i=0; i<4; i++) {
                boolean highU = i==1 || i==2, highV = i>=2;
                if (!positive) highU = !highU;
                float targetU = highU ? hi[0] : lo[0], targetV = highV ? hi[1] : lo[1];
                double best = Double.POSITIVE_INFINITY;
                int source = 0;
                for (int j=0; j<4; j++) {
                    double du = Float.intBitsToFloat(q.getVertices()[j*stride+u])-targetU;
                    double dv = Float.intBitsToFloat(q.getVertices()[j*stride+v])-targetV;
                    double score = du*du+dv*dv;
                    if (score<best) { best=score; source=j; }
                }
                System.arraycopy(q.getVertices(),source*stride,data,i*stride,stride);
                data[i*stride+axis]=Float.floatToRawIntBits(positive?max[axis]:min[axis]);
                data[i*stride+u]=Float.floatToRawIntBits(highU?max[u]:min[u]);
                data[i*stride+v]=Float.floatToRawIntBits(highV?max[v]:min[v]);
                data[i*stride+7]=(side.getStepX()*127 & 255) | ((side.getStepY()*127 & 255)<<8) | ((side.getStepZ()*127 & 255)<<16);
            }
            result.add(new BakedQuad(data,q.getTintIndex(),side,q.getSprite(),q.isShade(),q.hasAmbientOcclusion()));
        }
        return new TrackLodModel(original,result);
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rng) {
        return side == null ? faces : List.of();
    }
    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rng, ModelData data, RenderType type) {
        return getQuads(state,side,rng);
    }
}
