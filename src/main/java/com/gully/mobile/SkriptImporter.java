package com.gully.mobile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads tower locations out of the old service.sk's storage (plugins/Skript/variables.csv),
 * i.e. the {towers::<type>::<n>} list variables. Never runs automatically - only when a
 * technician uses /gullymobile import. Pure Java, no Bukkit types.
 */
final class SkriptImporter {

    /** key = the Skript identifier, e.g. "domestic::1". */
    record ImportedTower(String key, String type, String world, int x, int y, int z) {
    }

    private static final Pattern LINE = Pattern.compile("^(.+?), *([A-Za-z]+), *([0-9A-Fa-f]*)\\s*$");
    private static final Pattern TOWER = Pattern.compile("^towers::(domestic|wilds|nether)::(.+)$", Pattern.CASE_INSENSITIVE);

    private SkriptImporter() {
    }

    static List<ImportedTower> read(Path csv) throws IOException {
        List<ImportedTower> towers = new ArrayList<>();
        for (String line : Files.readAllLines(csv, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            Matcher m = LINE.matcher(line);
            if (!m.matches() || !m.group(2).equalsIgnoreCase("location")) continue;
            Matcher tm = TOWER.matcher(m.group(1).trim());
            if (!tm.matches()) continue;
            byte[] data;
            try {
                data = HexFormat.of().parseHex(m.group(3));
            } catch (IllegalArgumentException e) {
                continue;
            }
            String type = tm.group(1).toLowerCase();
            ImportedTower t = decodeLocation(type + "::" + tm.group(2), type, data);
            if (t != null) towers.add(t);
        }
        towers.sort(Comparator
                .comparingInt((ImportedTower t) -> GullyMobilePlugin.TOWER_TYPES.indexOf(t.type()))
                .thenComparingInt(t -> indexOf(t.key()))
                .thenComparing(ImportedTower::key));
        return towers;
    }

    private static int indexOf(String key) {
        try {
            return Integer.parseInt(key.substring(key.indexOf("::") + 2));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    private static ImportedTower decodeLocation(String key, String towerType, byte[] d) {
        int p = indexOf(d, ascii("name"), 0);
        if (p < 0) return null;
        p += 4;
        if (p < d.length && d[p] == 0x20) p++;          // string type tag
        if (p < d.length && (d[p] & 0xFF) == 0x80) p++; // short-string marker
        if (p >= d.length) return null;
        int len = d[p] & 0xFF;
        p++;
        if (p + len > d.length) return null;
        String world = new String(d, p, len, StandardCharsets.UTF_8);
        p += len;
        Double x = readDoubleField(d, 'x', p);
        Double y = readDoubleField(d, 'y', p);
        Double z = readDoubleField(d, 'z', p);
        if (x == null || y == null || z == null) return null;
        return new ImportedTower(key, towerType, world,
                (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    /** Field "<c>" encoded as: 0x01 (name length) 'c' 0x09 (double tag) + 8 bytes big-endian. */
    private static Double readDoubleField(byte[] d, char field, int from) {
        int i = indexOf(d, new byte[]{0x01, (byte) field, 0x09}, from);
        if (i < 0 || i + 3 + 8 > d.length) return null;
        long v = 0;
        for (int k = 0; k < 8; k++) v = (v << 8) | (d[i + 3 + k] & 0xFFL);
        return Double.longBitsToDouble(v);
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    private static int indexOf(byte[] hay, byte[] needle, int from) {
        outer:
        for (int i = Math.max(0, from); i <= hay.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }
}
