package com.gully.mobile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only snapshot of all towers, grouped by world and type, with block-centre coordinates
 * packed into flat double arrays. Rebuilt only when towers change, so the signal loop never
 * touches the tower map, Location objects or other worlds' towers.
 */
public final class TowerIndex {

    private static final int DOMESTIC = 0, WILDS = 1, NETHER = 2;
    private static final double[] NONE = new double[0];

    /** world name -> [type] -> {x0,y0,z0, x1,y1,z1, ...} */
    private final Map<String, double[][]> byWorld;

    private TowerIndex(Map<String, double[][]> byWorld) {
        this.byWorld = byWorld;
    }

    public static TowerIndex build(Collection<Tower> towers) {
        Map<String, List<List<Double>>> tmp = new HashMap<>();
        for (Tower t : towers) {
            int type = switch (t.type()) {
                case "wilds" -> WILDS;
                case "nether" -> NETHER;
                default -> DOMESTIC;
            };
            List<List<Double>> perType = tmp.computeIfAbsent(t.world(),
                    w -> List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>()));
            List<Double> l = perType.get(type);
            l.add(t.x() + 0.5);
            l.add(t.y() + 0.5);
            l.add(t.z() + 0.5);
        }
        Map<String, double[][]> out = new HashMap<>();
        tmp.forEach((world, perType) -> {
            double[][] arr = new double[3][];
            for (int i = 0; i < 3; i++) {
                List<Double> l = perType.get(i);
                arr[i] = l.isEmpty() ? NONE : l.stream().mapToDouble(Double::doubleValue).toArray();
            }
            out.put(world, arr);
        });
        return new TowerIndex(out);
    }

    /**
     * Squared distance to the nearest usable tower in the given world (+Infinity if none).
     * Domestic is always usable; wilds/nether depend on the plan.
     */
    public double nearestSq(String world, double x, double y, double z, boolean wilds, boolean nether) {
        double[][] w = byWorld.get(world);
        if (w == null) return Double.POSITIVE_INFINITY;
        double best = minSq(w[DOMESTIC], x, y, z, Double.POSITIVE_INFINITY);
        if (wilds) best = minSq(w[WILDS], x, y, z, best);
        if (nether) best = minSq(w[NETHER], x, y, z, best);
        return best;
    }

    private static double minSq(double[] c, double x, double y, double z, double best) {
        for (int i = 0; i < c.length; i += 3) {
            double dx = x - c[i], dy = y - c[i + 1], dz = z - c[i + 2];
            double d = dx * dx + dy * dy + dz * dz;
            if (d < best) best = d;
        }
        return best;
    }
}
