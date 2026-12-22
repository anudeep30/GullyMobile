package com.gully.mobile;

import org.bukkit.Location;

/**
 * A registered tower. Stored as block coordinates; distance is measured to the
 * block centre, exactly like Skript's "location of block".
 */
public record Tower(int id, String type, String world, int x, int y, int z) {

    /** Distance from a location to this tower's block centre, or +Infinity if in another world. */
    public double distanceTo(Location loc) {
        if (loc.getWorld() == null || !loc.getWorld().getName().equals(world)) {
            return Double.POSITIVE_INFINITY;
        }
        double dx = loc.getX() - (x + 0.5);
        double dy = loc.getY() - (y + 0.5);
        double dz = loc.getZ() - (z + 0.5);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public boolean isBlock(String worldName, int bx, int by, int bz) {
        return world.equals(worldName) && x == bx && y == by && z == bz;
    }
}
