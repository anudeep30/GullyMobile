package com.gully.mobile;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

public final class GullyMobilePlugin extends JavaPlugin {

    public static final List<String> TOWER_TYPES = List.of("domestic", "wilds", "nether");
    public static final List<String> PLANS = List.of("basic", "pro", "global");

    private final Map<Integer, Tower> towers = new LinkedHashMap<>();
    private final Set<UUID> admins = new LinkedHashSet<>();
    private int nextId = 1;
    private File dataFile;

    private double maxRange;
    private double removeRadius;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        maxRange = getConfig().getDouble("max-range", 200);
        removeRadius = getConfig().getDouble("remove-radius", 5);
        engine = new SignalEngine(maxRange);

        // Nothing is ever imported automatically - see /gullymobile import
        dataFile = new File(getDataFolder(), "data.yml");
        if (dataFile.exists()) {
            loadData();
        }

        GullyCommand cmd = new GullyCommand(this);
        PluginCommand pc = getCommand("gullymobile");
        if (pc != null) {
            pc.setExecutor(cmd);
            pc.setTabCompleter(cmd);
        }

        // --- CORE SIMULATION: signal recalculated every 2 s (as in the Skript); the 10-tick
        // timer in between only animates the blinking last bar. ---
        getServer().getScheduler().runTaskTimer(this, this::tick, 10L, 10L);
        getLogger().info("Loaded " + towers.size() + " tower(s) and " + admins.size() + " technician(s).");
    }

    @Override
    public void onDisable() {
        saveData();
    }

    // ------------------------------------------------------------------ signal

    private SignalEngine engine;
    private TowerIndex towerIndex;          // rebuilt lazily after any tower change
    private final Location scratch = new Location(null, 0, 0, 0);

    /** Players currently on their last bar -> their blinking display state. */
    private final Map<UUID, SignalEngine.State> blinking = new HashMap<>();
    private int tickCount;
    private boolean blinkOn = true;

    private TowerIndex towerIndex() {
        if (towerIndex == null) towerIndex = TowerIndex.build(towers.values());
        return towerIndex;
    }

    private void tick() {
        blinkOn = !blinkOn;
        if (tickCount++ % 4 == 0) {
            tickSignal(); // every 40 ticks = 2 seconds
            return;
        }
        // In between: flash the last bar for anyone about to lose connection.
        if (blinking.isEmpty()) return;
        blinking.entrySet().removeIf(e -> {
            Player p = getServer().getPlayer(e.getKey());
            if (p == null || !SignalEngine.isPhone(p.getInventory().getItemInMainHand())) return true;
            p.sendActionBar(blinkOn ? e.getValue().actionBar : e.getValue().actionBarOff);
            return false;
        });
    }

    private void tickSignal() {
        TowerIndex index = towerIndex();
        for (Player p : getServer().getOnlinePlayers()) {
            ItemStack tool = p.getInventory().getItemInMainHand();
            SignalEngine.Result r = null;
            if (tool.getType() == Material.RECOVERY_COMPASS) {
                Location loc = p.getLocation(scratch);
                r = engine.update(tool, index, loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ());
            }
            if (r == null) {                      // not holding a phone
                if (!blinking.isEmpty()) blinking.remove(p.getUniqueId());
                continue;
            }
            if (r.itemChanged()) p.getInventory().setItemInMainHand(tool);
            SignalEngine.State s = r.state();
            if (s.actionBarOff != null) {
                blinking.put(p.getUniqueId(), s);
                p.sendActionBar(blinkOn ? s.actionBar : s.actionBarOff);
            } else {
                if (!blinking.isEmpty()) blinking.remove(p.getUniqueId());
                p.sendActionBar(s.actionBar);
            }
        }
        scratch.setWorld(null); // don't keep a world reference alive between runs
    }

    // ------------------------------------------------------------------ phones

    /** SMARTPHONE FACTORY - same names/lore as the Skript makePlan function. */
    public ItemStack makePhone(String plan) {
        String name;
        String planLine;
        switch (plan) {
            case "pro" -> {
                name = "&bGully Mobile &6(Pro)";
                planLine = "&7Plan: &fDomestic + Wilds";
            }
            case "global" -> {
                name = "&bGully Mobile &d(Global)";
                planLine = "&7Plan: &dGlobal Access";
            }
            default -> {
                name = "&bGully Mobile &7(Basic)";
                planLine = "&7Plan: &fDomestic Only";
            }
        }
        ItemStack item = new ItemStack(Material.RECOVERY_COMPASS);
        ItemMeta meta = item.getItemMeta();
        meta.customName(Text.item(name));
        meta.lore(List.of(Text.item(planLine), Text.item("&7Signal: &8Checking...")));
        item.setItemMeta(meta);
        // hidden proof-of-issue tag (blocks anvil-renamed compasses from working as phones)
        String tag = PLANS.contains(plan) ? plan : "basic";
        item.editPersistentDataContainer(pdc ->
                pdc.set(SignalEngine.PHONE_KEY, org.bukkit.persistence.PersistentDataType.STRING, tag));
        return item;
    }

    // ------------------------------------------------------------------ towers / admins

    public Collection<Tower> towers() {
        return towers.values();
    }

    public Tower tower(int id) {
        return towers.get(id);
    }

    public Tower addTower(String type, String world, int x, int y, int z) {
        Tower t = new Tower(nextId++, type, world, x, y, z);
        towers.put(t.id(), t);
        towerIndex = null;
        saveData();
        return t;
    }

    public void removeTower(int id) {
        towers.remove(id);
        towerIndex = null;
        saveData();
    }

    public int clearTowers() {
        int n = towers.size();
        towers.clear();
        towerIndex = null;
        saveData();
        return n;
    }

    public boolean isAdmin(UUID uuid) {
        return admins.contains(uuid);
    }

    public void addAdmin(UUID uuid) {
        admins.add(uuid);
        saveData();
    }

    public void removeAdmin(UUID uuid) {
        admins.remove(uuid);
        saveData();
    }

    public double removeRadius() {
        return removeRadius;
    }

    // ------------------------------------------------------------------ persistence

    private void loadData() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(dataFile);
        nextId = y.getInt("next-id", 1);
        for (String s : y.getStringList("admins")) {
            try {
                admins.add(UUID.fromString(s));
            } catch (IllegalArgumentException ignored) {
            }
        }
        ConfigurationSection sec = y.getConfigurationSection("towers");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection t = sec.getConfigurationSection(key);
                if (t == null) continue;
                try {
                    int id = Integer.parseInt(key);
                    towers.put(id, new Tower(id, t.getString("type", "domestic"), t.getString("world", "world"),
                            t.getInt("x"), t.getInt("y"), t.getInt("z")));
                    nextId = Math.max(nextId, id + 1);
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    public void saveData() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next-id", nextId);
        y.set("admins", admins.stream().map(UUID::toString).toList());
        for (Tower t : towers.values()) {
            String k = "towers." + t.id();
            y.set(k + ".type", t.type());
            y.set(k + ".world", t.world());
            y.set(k + ".x", t.x());
            y.set(k + ".y", t.y());
            y.set(k + ".z", t.z());
        }
        try {
            y.save(dataFile);
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not save data.yml", e);
        }
    }

    // ------------------------------------------------------------------ import helpers

    /** The file /gullymobile import reads from (config: import.source-file, relative to the server folder). */
    public File importSourceFile() {
        String path = getConfig().getString("import.source-file", "plugins/Skript/variables.csv");
        File f = new File(path);
        return f.isAbsolute() ? f : new File(getServer().getWorldContainer(), path);
    }

    /**
     * Returns the loaded world name to use for a stored world name, or null if none fits.
     * If the exact world doesn't exist (e.g. "world_nether" from an older server layout) and
     * import.map-missing-worlds is on, the loaded world of the same dimension is used.
     */
    public String resolveWorld(String name) {
        if (getServer().getWorld(name) != null) return name;
        if (!getConfig().getBoolean("import.map-missing-worlds", true)) return null;
        String lower = name.toLowerCase(Locale.ROOT);
        World.Environment env = lower.endsWith("_nether") ? World.Environment.NETHER
                : lower.endsWith("_the_end") ? World.Environment.THE_END : World.Environment.NORMAL;
        return getServer().getWorlds().stream().filter(w -> w.getEnvironment() == env)
                .map(World::getName).findFirst().orElse(null);
    }

    public Tower findTower(String type, String world, int x, int y, int z) {
        for (Tower t : towers.values()) {
            if (t.type().equals(type) && t.isBlock(world, x, y, z)) return t;
        }
        return null;
    }
}
