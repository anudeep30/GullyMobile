package com.gully.mobile;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The per-phone signal calculation. Output is identical to the original Skript logic
 * (plus the 5G+ / blinking-last-bar rules); it is just done with as little work as possible:
 * <ul>
 *   <li>reads only the custom-name and lore components (no full ItemMeta copy)</li>
 *   <li>every possible lore line / action bar is parsed once, up front</li>
 *   <li>squared distances against a pre-built {@link TowerIndex}, one sqrt per phone</li>
 *   <li>the item is only written when the lore line actually changes</li>
 * </ul>
 */
public final class SignalEngine {

    /** One display state: what goes in lore line 2 and the action bar. */
    public static final class State {
        final Component loreLine;
        final String loreLegacy;
        public final Component actionBar;
        /** Action bar with the last bar hidden, or null if this state doesn't blink. */
        public final Component actionBarOff;

        State(String lore, String bar, String barOff) {
            this.loreLine = Text.item(lore);
            this.loreLegacy = Text.legacy(loreLine);
            this.actionBar = Text.of(bar);
            this.actionBarOff = barOff == null ? null : Text.of(barOff);
        }
    }

    /** Result of one update; {@code itemChanged} means the lore was rewritten. */
    public record Result(State state, boolean itemChanged) {
    }

    private final double maxRange;
    private final State noService;
    /** [0 = basic, 1 = pro/global][bars 0..5]; index 0 = "last bar" (shown as 1 blinking bar). */
    private final State[][] states = new State[2][6];

    public SignalEngine(double maxRange) {
        this.maxRange = maxRange;
        noService = new State("&7Signal: &c&l░░░░░ &8(No Service)", "&bGully Mobile &8| &cNo Service", null);
        for (int premium = 0; premium < 2; premium++) {
            for (int raw = 0; raw <= 5; raw++) {
                boolean lastBar = raw == 0;
                int bars = lastBar ? 1 : raw;
                // weak signal colours (all plans): 1 bar red, 2 bars orange, 3+ green
                String barColor = bars == 1 ? "&c" : bars == 2 ? "&6" : "&a";
                String v = barColor + "█".repeat(bars) + (bars < 5 ? "&7" + "░".repeat(5 - bars) : "");
                String tech = premium == 1
                        ? (bars >= 4 ? "&b5G+" : "&b5G")
                        : (bars < 2 ? "&eLTE" : "&b5G");
                String bar = "&bGully Mobile &f" + v + " " + tech;
                String off = lastBar ? "&bGully Mobile &f&7" + "░".repeat(5) + " " + tech : null;
                states[premium][raw] = new State("&7Signal: " + v + " &f" + tech, bar, off);
            }
        }
    }

    /** Cheap "is this a Gully Mobile phone" check (same rule as the Skript: name contains "Gully Mobile"). */
    public static boolean isPhone(ItemStack item) {
        return phoneKind(item) != NOT_A_PHONE;
    }

    /** Hidden tag that every phone from /gullymobile spawnplan carries. Players can't add it in survival. */
    public static final NamespacedKey PHONE_KEY = new NamespacedKey("gullymobile", "phone");

    static final int NOT_A_PHONE = 0, TAGGED = 1, LEGACY = 2;

    /** Plan lines of phones handed out before the anti-anvil fix (by the Skript or older plugin builds). */
    private static final Set<String> LEGACY_PLAN_LINES =
            Set.of("plan: domestic only", "plan: domestic + wilds", "plan: global access");

    /**
     * A phone needs the original name rule (name contains "Gully Mobile") AND proof it was issued:
     * either the hidden tag, or - for phones handed out before this fix - the exact original plan
     * lore line. An anvil can only change the name (no tag, no lore), so renamed compasses are rejected.
     */
    static int phoneKind(ItemStack item) {
        if (item.getType() != Material.RECOVERY_COMPASS) return NOT_A_PHONE;
        Component name = item.getData(DataComponentTypes.CUSTOM_NAME);
        if (name == null || !Text.plain(name).toLowerCase(Locale.ROOT).contains("gully mobile")) return NOT_A_PHONE;
        if (item.getPersistentDataContainer().has(PHONE_KEY)) return TAGGED;
        ItemLore lore = item.getData(DataComponentTypes.LORE);
        if (lore != null && !lore.lines().isEmpty()
                && LEGACY_PLAN_LINES.contains(Text.plain(lore.lines().get(0)).toLowerCase(Locale.ROOT).trim())) {
            return LEGACY;
        }
        return NOT_A_PHONE;
    }

    /**
     * Updates one held item. Returns null if the item isn't a phone.
     * (x, y, z) is the holder's position in {@code world}.
     */
    public Result update(ItemStack item, TowerIndex index, String world, double x, double y, double z) {
        int kind = phoneKind(item);
        if (kind == NOT_A_PHONE) return null;

        ItemLore lore = item.getData(DataComponentTypes.LORE);
        List<Component> lines = lore == null ? List.of() : lore.lines();
        String plan = lines.isEmpty() ? "" : Text.plain(lines.get(0)).toLowerCase(Locale.ROOT);
        boolean wilds = plan.contains("wilds") || plan.contains("global");
        boolean nether = plan.contains("global");

        double nearestSq = index.nearestSq(world, x, y, z, wilds, nether);
        double lowest = Math.sqrt(nearestSq); // +Infinity when there are no usable towers
        State state;
        if (lowest > maxRange) {
            state = noService;
        } else {
            int bars = (int) Math.round((1 - (lowest / maxRange)) * 5);
            bars = Math.max(0, Math.min(5, bars));
            state = states[wilds ? 1 : 0][bars];
        }

        // Older, untagged phones get the hidden tag the first time they're held (one-time write).
        boolean tagged = false;
        if (kind == LEGACY) {
            String planName = nether ? "global" : wilds ? "pro" : "basic";
            item.editPersistentDataContainer(pdc -> pdc.set(PHONE_KEY, PersistentDataType.STRING, planName));
            tagged = true;
        }

        // set line 2 of lore - only if it really differs (fast identity/equals check first)
        if (lines.size() >= 2) {
            Component current = lines.get(1);
            if (current.equals(state.loreLine) || Text.legacy(current).equals(state.loreLegacy)) {
                return new Result(state, tagged);
            }
        }
        List<Component> updated = new ArrayList<>(lines);
        while (updated.size() < 2) updated.add(Component.empty());
        updated.set(1, state.loreLine);
        item.setData(DataComponentTypes.LORE, ItemLore.lore(updated));
        return new Result(state, true);
    }
}
