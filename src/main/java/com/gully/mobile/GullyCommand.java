package com.gully.mobile;

import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class GullyCommand implements CommandExecutor, TabCompleter {

    private static final int TARGET_RANGE = 100;

    private final GullyMobilePlugin plugin;
    private final ImportFlow importFlow;

    GullyCommand(GullyMobilePlugin plugin) {
        this.plugin = plugin;
        this.importFlow = new ImportFlow(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";

        // Regular players (not OP, not a technician) may only view the tower list.
        if (!isTechnician(sender)) {
            switch (sub) {
                case "list" -> list(sender, args, false);
                case "" -> {
                    Text.send(sender, "&b--- &lGully Mobile &r&b---");
                    Text.send(sender, "&f/gullymobile list [domestic|wilds|nether] &7- towers, coordinates and distance");
                }
                default -> Text.send(sender, Text.ERR + "Error: Access Denied. Technician credentials required.");
            }
            return true;
        }

        switch (sub) {
            case "admin" -> admin(sender, args);
            case "addtower" -> addTower(sender, args);
            case "removetower" -> removeTower(sender, args);
            case "list" -> list(sender, args, true);
            case "import" -> importFlow.handle(sender, args);
            case "spawnplan" -> spawnPlan(sender, args);
            case "clear" -> clear(sender, args);
            default -> help(sender);
        }
        return true;
    }

    /** OPs, whitelisted technicians and the console. */
    private boolean isTechnician(CommandSender sender) {
        return !(sender instanceof Player p) || p.isOp() || plugin.isAdmin(p.getUniqueId());
    }

    // --- CLEAR ALL (two-step) ---
    private static final long CLEAR_CONFIRM_MS = 30_000;
    private final Map<String, Long> pendingClear = new HashMap<>();

    private void clear(CommandSender sender, String[] args) {
        String key = sender instanceof Player p ? p.getUniqueId().toString() : "#console";
        long now = System.currentTimeMillis();
        boolean confirm = args.length > 1 && args[1].equalsIgnoreCase("confirm");
        if (!confirm) {
            int n = plugin.towers().size();
            if (n == 0) {
                pendingClear.remove(key);
                Text.send(sender, Text.ERR + "There are no towers to clear.");
                return;
            }
            pendingClear.put(key, now);
            Text.send(sender, Text.ERR + "This will permanently delete all &f" + n + "&c tower(s).");
            sender.sendMessage(Text.of("&7Type &c/gullymobile clear confirm &7within 30 seconds to confirm.")
                    .clickEvent(ClickEvent.suggestCommand("/gullymobile clear confirm")));
            return;
        }
        Long requested = pendingClear.remove(key);
        if (requested == null || now - requested > CLEAR_CONFIRM_MS) {
            Text.send(sender, Text.ERR + "Nothing to confirm. Type &f/gullymobile clear &cfirst.");
            return;
        }
        int n = plugin.clearTowers();
        Text.send(sender, Text.OK + "&cAll network hardware decommissioned. &7(" + n + " tower(s) removed)");
    }

    // --- ADMIN WHITELIST ---
    private void admin(CommandSender sender, String[] args) {
        if (sender instanceof Player p && !p.isOp()) {
            Text.send(sender, Text.ERR + "Only OPs can manage the technician whitelist.");
            return;
        }
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        // Player name may be in position 3 or 4 (the Skript had an optional number slot in between)
        String targetName = args.length > 2 ? args[args.length - 1] : null;
        if (!(action.equals("add") || action.equals("remove")) || targetName == null) {
            Text.send(sender, "&cUsage: /gullymobile admin <add|remove> <player>");
            return;
        }
        OfflinePlayer target = resolvePlayer(targetName);
        String shown = target.getName() != null ? target.getName() : targetName;
        if (action.equals("add")) {
            plugin.addAdmin(target.getUniqueId());
            Text.send(sender, Text.OK + "&a" + shown + " added to the technician whitelist.");
        } else {
            plugin.removeAdmin(target.getUniqueId());
            Text.send(sender, Text.OK + "&c" + shown + " removed from the technician whitelist.");
        }
    }

    @SuppressWarnings("deprecation")
    private OfflinePlayer resolvePlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) return cached;
        return Bukkit.getOfflinePlayer(name); // same lookup Skript's <offlineplayer> argument used
    }

    // --- TOWER MANAGEMENT ---
    private void addTower(CommandSender sender, String[] args) {
        String type = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        if (!GullyMobilePlugin.TOWER_TYPES.contains(type)) {
            Text.send(sender, "&cUsage: /gullymobile addtower <domestic|wilds|nether>");
            return;
        }
        if (!(sender instanceof Player player)) {
            Text.send(sender, Text.ERR + "Only players can register towers.");
            return;
        }
        Block block = player.getTargetBlockExact(TARGET_RANGE);
        if (block == null) {
            Text.send(sender, Text.ERR + "Look at a block (within " + TARGET_RANGE + " blocks) to register a tower.");
            return;
        }
        String world = block.getWorld().getName();
        for (Tower t : plugin.towers()) {
            if (t.type().equals(type) && t.isBlock(world, block.getX(), block.getY(), block.getZ())) {
                Text.send(sender, Text.ERR + "A " + type + " tower is already registered on that block (#" + t.id() + ").");
                return;
            }
        }
        Tower t = plugin.addTower(type, world, block.getX(), block.getY(), block.getZ());
        Text.send(sender, Text.OK + "&a" + type + " tower registered in world: &f" + world
                + " &7(#" + t.id() + " at " + t.x() + ", " + t.y() + ", " + t.z() + ")");
    }

    /**
     * FIXED removal. Works in any of these ways:
     * /gullymobile removetower <id>  - remove by ID from /gullymobile list (works from anywhere / console)
     * /gullymobile removetower       - remove the tower block you are looking at, or else the
     * single nearest tower within remove-radius of you.
     */
    private void removeTower(CommandSender sender, String[] args) {
        if (args.length > 1) {
            String raw = args[1].startsWith("#") ? args[1].substring(1) : args[1];
            int id;
            try {
                id = Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                Text.send(sender, "&cUsage: /gullymobile removetower [id]");
                return;
            }
            Tower t = plugin.tower(id);
            if (t == null) {
                Text.send(sender, Text.ERR + "No tower with ID #" + id + ". Use /gullymobile list");
                return;
            }
            plugin.removeTower(id);
            Text.send(sender, Text.OK + "&cRemoved " + t.type() + " tower #" + t.id()
                    + " &7(" + t.world() + ": " + t.x() + ", " + t.y() + ", " + t.z() + ")");
            return;
        }

        if (!(sender instanceof Player player)) {
            Text.send(sender, "&cUsage (console): /gullymobile removetower <id>");
            return;
        }

        Tower found = null;
        Block looked = player.getTargetBlockExact(TARGET_RANGE);
        if (looked != null) {
            for (Tower t : plugin.towers()) {
                if (t.isBlock(looked.getWorld().getName(), looked.getX(), looked.getY(), looked.getZ())) {
                    found = t;
                    break;
                }
            }
        }
        if (found == null) {
            Location loc = player.getLocation();
            double best = plugin.removeRadius();
            for (Tower t : plugin.towers()) {
                double d = t.distanceTo(loc);
                if (d < best) {
                    best = d;
                    found = t;
                }
            }
        }
        if (found == null) {
            Text.send(sender, Text.ERR + "No tower found nearby (within " + fmt(plugin.removeRadius()) + " blocks).");
            Text.send(sender, "&7Tip: look at the tower block, or use &f/gullymobile list &7+ &f/gullymobile removetower <id>");
            return;
        }
        plugin.removeTower(found.id());
        Text.send(sender, Text.OK + "&cRemoved nearest " + found.type() + " tower. &7(#" + found.id() + ")");
    }

    // --- TOWER LIST (everyone; remove shortcut only for technicians) ---
    private void list(CommandSender sender, String[] args, boolean technician) {
        String filter = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : null;
        if (filter != null && !GullyMobilePlugin.TOWER_TYPES.contains(filter)) {
            Text.send(sender, "&cUsage: /gullymobile list [domestic|wilds|nether]");
            return;
        }
        List<Tower> shown = plugin.towers().stream()
                .filter(t -> filter == null || t.type().equals(filter))
                .sorted(Comparator.comparingInt((Tower t) -> GullyMobilePlugin.TOWER_TYPES.indexOf(t.type()))
                        .thenComparingInt(Tower::id))
                .toList();

        Text.send(sender, "&b--- &lGully Mobile Towers &r&b(" + shown.size() + ") ---");
        if (shown.isEmpty()) {
            Text.send(sender, "&7No towers registered.");
            return;
        }
        Location here = sender instanceof Player p ? p.getLocation() : null;
        Map<String, String> colors = Map.of("domestic", "&a", "wilds", "&6", "nether", "&d");
        for (Tower t : shown) {
            String line = (technician ? "&7#" + t.id() + " " : "&7- ") + colors.getOrDefault(t.type(), "&f") + t.type()
                    + " &8| &f" + t.world() + " &8| &fX: " + t.x() + " Y: " + t.y() + " Z: " + t.z();
            if (here != null) {
                double d = t.distanceTo(here);
                if (Double.isFinite(d)) line += " &8(" + Math.round(d) + "m)";
            }
            if (!technician) {                    // plain text: nothing to click
                Text.send(sender, line);
                continue;
            }
            sender.sendMessage(Text.of(line)
                    .hoverEvent(HoverEvent.showText(Text.of("&7Click to &cremove &7tower")))
                    .clickEvent(ClickEvent.suggestCommand("/gullymobile removetower " + t.id())));
        }
    }

    // --- PLAN DISPENSER ---
    private void spawnPlan(CommandSender sender, String[] args) {
        String plan = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        int amount = 1;
        boolean ok = GullyMobilePlugin.PLANS.contains(plan);
        if (ok && args.length > 2) {
            try {
                amount = Integer.parseInt(args[2]);
                ok = amount > 0;
            } catch (NumberFormatException e) {
                ok = false;
            }
        }
        if (!ok) {
            Text.send(sender, "&cUsage: /gullymobile spawnplan <basic|pro|global> [quantity]");
            return;
        }
        if (!(sender instanceof Player player)) {
            Text.send(sender, Text.ERR + "Only players can receive devices.");
            return;
        }
        ItemStack phone = plugin.makePhone(plan);
        int left = amount;
        while (left > 0) {
            ItemStack stack = phone.clone();
            int n = Math.min(left, stack.getMaxStackSize());
            stack.setAmount(n);
            left -= n;
            player.getInventory().addItem(stack).values()
                    .forEach(over -> player.getWorld().dropItemNaturally(player.getLocation(), over));
        }
        Text.send(sender, Text.OK + "&aIssued " + amount + " device(s) with " + plan + " plan.");
    }

    private void help(CommandSender sender) {
        Text.send(sender, "&b--- &lGully Mobile Help &r&b---");
        Text.send(sender, "&f/gullymobile admin <add|remove> <player>");
        Text.send(sender, "&f/gullymobile addtower <domestic|wilds|nether>");
        Text.send(sender, "&f/gullymobile removetower [id]");
        Text.send(sender, "&f/gullymobile list [domestic|wilds|nether]");
        Text.send(sender, "&f/gullymobile import &7(pick old towers to bring in)");
        Text.send(sender, "&f/gullymobile import <domestic|wilds|nether> [world] <x> <y> <z>");
        Text.send(sender, "&f/gullymobile spawnplan <basic|pro|global> [quantity]");
        Text.send(sender, "&f/gullymobile clear &7(asks you to confirm)");
    }

    private static String fmt(double d) {
        return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    // --- TAB COMPLETION ---
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        String a1 = args.length > 1 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (!isTechnician(sender)) {                 // regular players only see "list"
            if (args.length == 1) options.add("list");
            else if (args.length == 2 && a1.equals("list")) options.addAll(GullyMobilePlugin.TOWER_TYPES);
            return StringUtil.copyPartialMatches(args[args.length - 1], options, new ArrayList<>());
        }
        if (a1.equals("import")) {
            return StringUtil.copyPartialMatches(args[args.length - 1], importFlow.complete(sender, args), new ArrayList<>());
        }
        switch (args.length) {
            case 1 -> options.addAll(List.of("admin", "addtower", "removetower", "list", "import", "spawnplan", "clear"));
            case 2 -> {
                switch (a1) {
                    case "admin" -> options.addAll(List.of("add", "remove"));
                    case "addtower", "list" -> options.addAll(GullyMobilePlugin.TOWER_TYPES);
                    case "spawnplan" -> options.addAll(GullyMobilePlugin.PLANS);
                    case "removetower" -> plugin.towers().forEach(t -> options.add(String.valueOf(t.id())));
                    case "clear" -> options.add("confirm");
                    default -> {
                    }
                }
            }
            case 3 -> {
                if (a1.equals("admin")) options.addAll(playerNames());
                else if (a1.equals("spawnplan")) options.addAll(List.of("1", "16", "32", "64"));
            }
            case 4 -> {
                if (a1.equals("admin")) options.addAll(playerNames());
            }
            default -> {
            }
        }
        return StringUtil.copyPartialMatches(args[args.length - 1], options, new ArrayList<>());
    }

    private static Set<String> playerNames() {
        Set<String> names = new LinkedHashSet<>();
        Bukkit.getOnlinePlayers().forEach(p -> names.add(p.getName()));
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op.getName() != null) names.add(op.getName());
        }
        return names;
    }
}
