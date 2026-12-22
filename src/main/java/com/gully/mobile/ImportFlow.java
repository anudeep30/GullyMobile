package com.gully.mobile;

import com.gully.mobile.SkriptImporter.ImportedTower;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * /gullymobile import
 *   (no args) | list           show towers in the import file with checkboxes
 *   toggle <n>                 select/unselect one (what clicking a line does)
 *   select <n|a-b|all|type|key>...    add to selection
 *   deselect <...>             remove from selection
 *   confirm                    import the selected towers
 *   cancel                     clear the selection
 *   <n|a-b|all|type|key>...    import those right away (no selection step)
 *   <type> [world] <x> <y> <z> add a tower at typed coordinates (~ = your position)
 */
final class ImportFlow {

    private static final String CMD = "/gullymobile import";

    private static final class Session {
        List<ImportedTower> candidates = List.of();
        final Set<Integer> selected = new TreeSet<>(); // 1-based numbers
    }

    private final GullyMobilePlugin plugin;
    private final Map<String, Session> sessions = new HashMap<>();
    private int unknownCount; // bumped whenever resolve() hits a token it can't match

    ImportFlow(GullyMobilePlugin plugin) {
        this.plugin = plugin;
    }

    void handle(CommandSender sender, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";

        // Direct coordinates: import <type> [world] <x> <y> <z>
        if (GullyMobilePlugin.TOWER_TYPES.contains(sub) && (args.length == 5 || args.length == 6)) {
            importCoordinates(sender, args);
            return;
        }

        switch (sub) {
            case "list" -> {
                if (load(sender, true) != null) show(sender);
            }
            case "toggle" -> {
                Session s = load(sender, false);
                if (s == null) return;
                if (args.length < 3) {
                    Text.send(sender, "&cUsage: " + CMD + " toggle <number>");
                    return;
                }
                for (int n : resolve(sender, s, args, 2)) {
                    if (!s.selected.remove(n)) s.selected.add(n);
                }
                show(sender);
            }
            case "select", "deselect", "unselect" -> {
                Session s = load(sender, false);
                if (s == null) return;
                if (args.length < 3) {
                    Text.send(sender, "&cUsage: " + CMD + " " + sub + " <numbers|ranges|all|type>");
                    return;
                }
                Set<Integer> picked = resolve(sender, s, args, 2);
                if (sub.equals("select")) s.selected.addAll(picked);
                else s.selected.removeAll(picked);
                show(sender);
            }
            case "confirm" -> {
                Session s = load(sender, false);
                if (s == null) return;
                if (s.selected.isEmpty()) {
                    Text.send(sender, Text.ERR + "Nothing selected. Use " + CMD + " to pick towers first.");
                    return;
                }
                doImport(sender, s, new TreeSet<>(s.selected));
                s.selected.clear();
            }
            case "cancel", "clear" -> {
                Session s = sessions.get(key(sender));
                if (s != null) s.selected.clear();
                Text.send(sender, Text.OK + "&7Import selection cleared. Nothing was imported.");
            }
            default -> {
                // Direct import: numbers, ranges, all, type names or Skript keys
                Session s = load(sender, false);
                if (s == null) return;
                int before = unknownCount;
                Set<Integer> picked = resolve(sender, s, args, 1);
                if (unknownCount != before) {
                    Text.send(sender, Text.ERR + "Nothing imported. Fix the item(s) above and try again.");
                    return;
                }
                if (picked.isEmpty()) {
                    Text.send(sender, "&cUsage: " + CMD + " [list|select|deselect|confirm|cancel|<numbers>|<type> [world] <x> <y> <z>]");
                    return;
                }
                doImport(sender, s, picked);
            }
        }
    }

    // ------------------------------------------------------------------ loading

    private String key(CommandSender sender) {
        return sender instanceof Player p ? p.getUniqueId().toString() : "#console";
    }

    /** Reads the import file. refresh=true always re-reads; otherwise reuses the last list shown. */
    private Session load(CommandSender sender, boolean refresh) {
        Session s = sessions.computeIfAbsent(key(sender), k -> new Session());
        if (!refresh && !s.candidates.isEmpty()) return s;
        File file = plugin.importSourceFile();
        if (!file.isFile()) {
            Text.send(sender, Text.ERR + "No import file found at &f" + file.getPath());
            Text.send(sender, "&7Set &fimport.source-file &7in plugins/GullyMobile/config.yml, or type coordinates:");
            Text.send(sender, "&f" + CMD + " <domestic|wilds|nether> [world] <x> <y> <z>");
            return null;
        }
        try {
            List<ImportedTower> fresh = SkriptImporter.read(file.toPath());
            if (!fresh.equals(s.candidates)) s.selected.clear();
            s.candidates = fresh;
        } catch (Exception e) {
            Text.send(sender, Text.ERR + "Could not read " + file.getName() + ": " + e.getMessage());
            return null;
        }
        if (s.candidates.isEmpty()) {
            Text.send(sender, Text.ERR + "No towers found in &f" + file.getPath());
            return null;
        }
        return s;
    }

    // ------------------------------------------------------------------ selection

    /** Turns tokens like "3", "1-4", "all", "wilds", "domestic::2" into candidate numbers. */
    private Set<Integer> resolve(CommandSender sender, Session s, String[] args, int from) {
        Set<Integer> out = new TreeSet<>();
        List<String> unknown = new ArrayList<>();
        int size = s.candidates.size();
        for (int i = from; i < args.length; i++) {
            String tok = args[i].toLowerCase(Locale.ROOT).replace(",", "");
            if (tok.isEmpty()) continue;
            boolean matched = false;
            if (tok.equals("all")) {
                for (int n = 1; n <= size; n++) if (importable(s, n)) out.add(n);
                matched = true;
            } else if (GullyMobilePlugin.TOWER_TYPES.contains(tok)) {
                for (int n = 1; n <= size; n++) {
                    if (s.candidates.get(n - 1).type().equals(tok) && importable(s, n)) out.add(n);
                }
                matched = true;
            } else if (tok.matches("\\d+-\\d+")) {
                String[] p = tok.split("-");
                int a = Integer.parseInt(p[0]), b = Integer.parseInt(p[1]);
                for (int n = Math.min(a, b); n <= Math.max(a, b); n++) {
                    if (n >= 1 && n <= size) {
                        out.add(n);
                        matched = true;
                    }
                }
            } else if (tok.matches("\\d+")) {
                int n = Integer.parseInt(tok);
                if (n >= 1 && n <= size) {
                    out.add(n);
                    matched = true;
                }
            } else {
                String k = tok.startsWith("towers::") ? tok.substring(8) : tok;
                for (int n = 1; n <= size; n++) {
                    if (s.candidates.get(n - 1).key().equalsIgnoreCase(k)) {
                        out.add(n);
                        matched = true;
                    }
                }
            }
            if (!matched) unknown.add(args[i]);
        }
        if (!unknown.isEmpty()) {
            unknownCount++;
            Text.send(sender, Text.ERR + "Not in the import list: &f" + String.join(", ", unknown)
                    + " &7(valid numbers: 1-" + size + ")");
        }
        return out;
    }

    private Status status(Session s, int n) {
        ImportedTower c = s.candidates.get(n - 1);
        String world = plugin.resolveWorld(c.world());
        if (world == null) return Status.NO_WORLD;
        if (plugin.findTower(c.type(), world, c.x(), c.y(), c.z()) != null) return Status.EXISTS;
        return Status.READY;
    }

    private boolean importable(Session s, int n) {
        return status(s, n) == Status.READY;
    }

    private enum Status { READY, EXISTS, NO_WORLD }

    // ------------------------------------------------------------------ display

    private void show(CommandSender sender) {
        Session s = sessions.get(key(sender));
        s.selected.removeIf(n -> !importable(s, n)); // drop anything already imported meanwhile
        Text.send(sender, "&b--- &lImport Towers &r&b(" + s.candidates.size() + " in "
                + plugin.importSourceFile().getName() + ") ---");
        Map<String, String> colors = Map.of("domestic", "&a", "wilds", "&6", "nether", "&d");
        for (int n = 1; n <= s.candidates.size(); n++) {
            ImportedTower c = s.candidates.get(n - 1);
            Status st = status(s, n);
            String box = switch (st) {
                case EXISTS -> "&8[added]";
                case NO_WORLD -> "&c[no world]";
                case READY -> s.selected.contains(n) ? "&a[✔]" : "&7[  ]";
            };
            String world = plugin.resolveWorld(c.world());
            String worldText = world == null || world.equals(c.world()) ? c.world() : c.world() + " → " + world;
            String line = box + " &f" + n + ". " + colors.getOrDefault(c.type(), "&f") + c.type()
                    + " &8| &f" + worldText + " &8| &fX: " + c.x() + " Y: " + c.y() + " Z: " + c.z()
                    + " &8(" + c.key() + ")";
            Component comp = Text.of(line);
            if (st == Status.READY) {
                comp = comp.hoverEvent(HoverEvent.showText(Text.of(s.selected.contains(n)
                                ? "&7Click to &cunselect" : "&7Click to &aselect")))
                        .clickEvent(ClickEvent.runCommand(CMD + " toggle " + n));
            } else {
                comp = comp.hoverEvent(HoverEvent.showText(Text.of(st == Status.EXISTS
                        ? "&7Already in your network" : "&7World '" + c.world() + "' doesn't exist on this server")));
            }
            sender.sendMessage(comp);
        }
        Component buttons = Component.empty()
                .append(button("&a&l[Import selected (" + s.selected.size() + ")]", CMD + " confirm", "&7Import the ticked towers"))
                .append(Text.of("  "))
                .append(button("&b[Select all]", CMD + " select all", "&7Tick every tower that isn't added yet"))
                .append(Text.of("  "))
                .append(button("&c[Cancel]", CMD + " cancel", "&7Clear the selection, import nothing"));
        sender.sendMessage(buttons);
        Text.send(sender, "&7Or type: &f" + CMD + " select 1 3 5-7 &7then &f" + CMD + " confirm");
    }

    private static Component button(String label, String command, String hover) {
        return Text.of(label).hoverEvent(HoverEvent.showText(Text.of(hover))).clickEvent(ClickEvent.runCommand(command));
    }

    // ------------------------------------------------------------------ importing

    private void doImport(CommandSender sender, Session s, Set<Integer> numbers) {
        int added = 0, existed = 0, noWorld = 0;
        for (int n : numbers) {
            ImportedTower c = s.candidates.get(n - 1);
            String world = plugin.resolveWorld(c.world());
            if (world == null) {
                noWorld++;
                continue;
            }
            if (plugin.findTower(c.type(), world, c.x(), c.y(), c.z()) != null) {
                existed++;
                continue;
            }
            Tower t = plugin.addTower(c.type(), world, c.x(), c.y(), c.z());
            added++;
            Text.send(sender, "&7  + #" + t.id() + " " + t.type() + " &8| &f" + t.world()
                    + " &8| &fX: " + t.x() + " Y: " + t.y() + " Z: " + t.z());
        }
        String msg = Text.OK + "&aImported " + added + " tower(s).";
        if (existed > 0) msg += " &7" + existed + " already added.";
        if (noWorld > 0) msg += " &c" + noWorld + " skipped (world missing).";
        Text.send(sender, msg);
    }

    private void importCoordinates(CommandSender sender, String[] args) {
        String type = args[1].toLowerCase(Locale.ROOT);
        Player player = sender instanceof Player p ? p : null;
        String world;
        int off;
        if (args.length == 6) {
            world = plugin.getServer().getWorld(args[2]) != null ? args[2] : null;
            if (world == null) {
                Text.send(sender, Text.ERR + "Unknown world &f" + args[2] + "&c. Worlds: &f"
                        + String.join(", ", plugin.getServer().getWorlds().stream().map(w -> w.getName()).toList()));
                return;
            }
            off = 3;
        } else {
            if (player == null) {
                Text.send(sender, "&cUsage (console): " + CMD + " <type> <world> <x> <y> <z>");
                return;
            }
            world = player.getWorld().getName();
            off = 2;
        }
        Block here = player != null ? player.getLocation().getBlock() : null;
        Integer x = coord(args[off], here == null ? null : here.getX());
        Integer y = coord(args[off + 1], here == null ? null : here.getY());
        Integer z = coord(args[off + 2], here == null ? null : here.getZ());
        if (x == null || y == null || z == null) {
            Text.send(sender, "&cUsage: " + CMD + " <domestic|wilds|nether> [world] <x> <y> <z> &7(whole numbers, ~ = your position)");
            return;
        }
        Tower existing = plugin.findTower(type, world, x, y, z);
        if (existing != null) {
            Text.send(sender, Text.ERR + "A " + type + " tower is already registered there (#" + existing.id() + ").");
            return;
        }
        Tower t = plugin.addTower(type, world, x, y, z);
        Text.send(sender, Text.OK + "&a" + type + " tower registered in world: &f" + world
                + " &7(#" + t.id() + " at " + t.x() + ", " + t.y() + ", " + t.z() + ")");
    }

    /** Parses "120", "-45", "~" or "~5" (relative needs a player position). */
    private static Integer coord(String raw, Integer base) {
        try {
            if (raw.startsWith("~")) {
                if (base == null) return null;
                return raw.length() == 1 ? base : base + Integer.parseInt(raw.substring(1));
            }
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ tab completion

    List<String> complete(CommandSender sender, String[] args) {
        List<String> out = new ArrayList<>();
        Session s = sessions.get(key(sender));
        if (args.length == 2) {
            out.addAll(List.of("list", "select", "deselect", "confirm", "cancel", "all"));
            out.addAll(GullyMobilePlugin.TOWER_TYPES);
            if (s != null) for (int n = 1; n <= s.candidates.size(); n++) out.add(String.valueOf(n));
        } else if (args.length >= 3) {
            String sub = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("select") || sub.equals("deselect") || sub.equals("toggle")) {
                out.add("all");
                out.addAll(GullyMobilePlugin.TOWER_TYPES);
                if (s != null) for (int n = 1; n <= s.candidates.size(); n++) out.add(String.valueOf(n));
            } else if (GullyMobilePlugin.TOWER_TYPES.contains(sub)) {
                if (args.length == 3) plugin.getServer().getWorlds().forEach(w -> out.add(w.getName()));
                out.add("~");
            }
        }
        return out;
    }
}
