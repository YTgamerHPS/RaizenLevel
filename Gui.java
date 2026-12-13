package dev.ytgamerhps.raizenlevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

/** The /levels menu and the leaderboard menu. All texts come from config.yml. */
final class Gui implements Listener {

    static final class Holder implements InventoryHolder {
        final boolean top;
        final int page;
        private Inventory inv;

        Holder(boolean top, int page) {
            this.top = top;
            this.page = page;
        }

        void set(Inventory inv) {
            this.inv = inv;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final int PER_PAGE = 45;
    private final RaizenLevel plugin;

    Gui(RaizenLevel plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ helpers

    static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.US, "%.1f", v);
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    private Component c(String s) {
        return RaizenLevel.MM.deserialize(s).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** gui.text.<key> with %placeholders% replaced. */
    private String t(String key, String... kv) {
        return plugin.fmt(cfg().getString("gui.text." + key, key), kv);
    }

    private Material mat(String key, Material def) {
        Material m = Material.matchMaterial(cfg().getString(key, def.name()));
        return m == null ? def : m;
    }

    private ItemStack item(Material m, String name, List<String> lore, boolean glint) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        if (lore != null) {
            List<Component> l = new ArrayList<>();
            for (String s : lore) {
                l.add(c(s));
            }
            meta.lore(l);
        }
        if (glint) {
            meta.setEnchantmentGlintOverride(true);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack filler() {
        return item(mat("gui.filler", Material.BLACK_STAINED_GLASS_PANE), " ", null, false);
    }

    private String bar(double ratio) {
        int filled = (int) Math.round(Math.max(0, Math.min(1, ratio)) * 20);
        return "<green>" + "|".repeat(filled) + "<dark_gray>" + "|".repeat(20 - filled)
                + " <white>" + (int) Math.round(ratio * 100) + "%";
    }

    // ------------------------------------------------------------------ main menu

    void openMain(Player p) {
        LevelManager lm = plugin.levels();
        PlayerData d = plugin.store().get(p);

        Holder h = new Holder(false, 0);
        Inventory inv = Bukkit.createInventory(h, 54, plugin.comp(plugin.msg("gui.title")));
        h.set(inv);

        ItemStack filler = filler();
        for (int i = 0; i < 54; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                inv.setItem(i, filler);
            }
        }

        inv.setItem(4, profile(p, d));

        List<Integer> slots = cfg().getIntegerList("gui.level-slots");
        for (int i = 0; i < lm.size() && i < slots.size(); i++) {
            int slot = slots.get(i);
            if (slot >= 0 && slot < 54) {
                inv.setItem(slot, levelItem(p, d, lm.get(i + 1)));
            }
        }

        Set<String> used = lm.used();
        for (Criterion cr : lm.criteria()) {
            if (cr.slot >= 0 && cr.slot < 54 && used.contains(cr.id)) {
                inv.setItem(cr.slot, statItem(p, d, cr));
            }
        }

        int lb = cfg().getInt("gui.leaderboard-slot", 49);
        if (lb >= 0 && lb < 54) {
            inv.setItem(lb, item(mat("gui.leaderboard-icon", Material.GOLDEN_HELMET),
                    t("leaderboard-name"), cfg().getStringList("gui.leaderboard-lore"), true));
        }
        p.openInventory(inv);
    }

    private ItemStack profile(Player p, PlayerData d) {
        LevelManager lm = plugin.levels();
        Level lv = lm.get(d.level);
        Level next = lm.get(d.level + 1);

        List<String> lore = new ArrayList<>();
        lore.add("");
        if (lv != null) {
            lore.add(t("profile-level", "%number%", String.valueOf(lv.number), "%name%", lv.name, "%prefix%", lv.prefix));
        }
        if (next == null) {
            lore.add(t("profile-max"));
        } else {
            lore.add(t("profile-next", "%number%", String.valueOf(next.number), "%name%", next.name));
            lore.add(t("profile-progress", "%bar%", bar(lm.progress(p, d, next))));
        }

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta m = (SkullMeta) head.getItemMeta();
        m.setOwningPlayer(p);
        m.displayName(c(t("profile-name", "%player%", p.getName())));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(c(s));
        }
        m.lore(l);
        head.setItemMeta(m);
        return head;
    }

    private ItemStack levelItem(Player p, PlayerData d, Level lv) {
        LevelManager lm = plugin.levels();
        boolean unlocked = lv.number < d.level;
        boolean current = lv.number == d.level;
        boolean next = lv.number == d.level + 1;

        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(t("prefix-line", "%prefix%", lv.prefix));
        lore.add("");

        if (!unlocked && !current && !lv.requirements.isEmpty()) {
            lore.add(t("requirements-header"));
            for (Map.Entry<String, Double> en : lv.requirements.entrySet()) {
                Criterion cr = lm.criterion(en.getKey());
                if (cr == null) {
                    continue;
                }
                double v = cr.value(plugin, p, d);
                lore.add(t(v >= en.getValue() ? "req-met" : "req-missing", "%display%", cr.display,
                        "%current%", num(v) + cr.suffix, "%need%", num(en.getValue()) + cr.suffix));
            }
            lore.add("");
        }
        if (!lv.description.isEmpty()) {
            lore.add(t("rewards-header"));
            for (String line : lv.description) {
                lore.add(" " + line);
            }
            lore.add("");
        }

        if (unlocked) {
            lore.add(t("status-unlocked"));
        } else if (current) {
            lore.add(t("status-current"));
        } else if (next) {
            lore.add(lm.meets(p, d, lv) ? t("status-next-ready") : t("status-next-locked"));
        } else {
            lore.add(t("status-later"));
        }

        ItemStack it = item(lv.icon, t("level-title", "%number%", String.valueOf(lv.number), "%name%", lv.name),
                lore, unlocked || current);
        it.setAmount(Math.max(1, Math.min(64, lv.number)));
        return it;
    }

    private ItemStack statItem(Player p, PlayerData d, Criterion cr) {
        LevelManager lm = plugin.levels();
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add(t("stat-current", "%current%", num(cr.value(plugin, p, d)) + cr.suffix));
        Level next = lm.get(d.level + 1);
        if (next != null && next.requirements.containsKey(cr.id)) {
            lore.add(t("stat-next", "%need%", num(next.requirements.get(cr.id)) + cr.suffix, "%name%", next.name));
        }
        if (!cr.lore.isEmpty()) {
            lore.add("");
            lore.addAll(cr.lore);
        }
        return item(cr.icon, t("stat-name", "%display%", cr.display), lore, false);
    }

    // ------------------------------------------------------------------ leaderboard

    void openTop(Player p, int page) {
        List<PlayerData> list = plugin.leaderboard();
        int pages = Math.max(1, (list.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.max(0, Math.min(page, pages - 1));

        Holder h = new Holder(true, page);
        Inventory inv = Bukkit.createInventory(h, 54, plugin.comp(plugin.msg("gui.top-title")));
        h.set(inv);

        ItemStack filler = filler();
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, filler);
        }

        LevelManager lm = plugin.levels();
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = page * PER_PAGE + i;
            if (idx >= list.size()) {
                break;
            }
            PlayerData d = list.get(idx);
            Level lv = lm.get(d.level);

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta m = (SkullMeta) head.getItemMeta();
            m.setOwningPlayer(Bukkit.getOfflinePlayer(d.uuid));
            m.displayName(c(t("top-name", "%rank%", String.valueOf(idx + 1), "%player%", d.name)));
            List<Component> lore = new ArrayList<>();
            for (String s : cfg().getStringList("gui.top-lore")) {
                lore.add(c(plugin.fmt(s, "%level%", String.valueOf(d.level), "%name%", lv == null ? "?" : lv.name,
                        "%prefix%", lv == null ? "" : lv.prefix, "%votes%", String.valueOf(d.votes),
                        "%playtime%", num(d.minutes / 60.0))));
            }
            m.lore(lore);
            head.setItemMeta(m);
            inv.setItem(i, head);
        }

        if (page > 0) {
            inv.setItem(48, item(Material.ARROW, t("prev-name"), null, false));
        }
        inv.setItem(49, item(Material.BARRIER, t("back-name"),
                List.of(t("page-line", "%page%", String.valueOf(page + 1), "%pages%", String.valueOf(pages))), false));
        if (page < pages - 1) {
            inv.setItem(50, item(Material.ARROW, t("next-name"), null, false));
        }
        p.openInventory(inv);
    }

    // ------------------------------------------------------------------ clicks

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) {
            return;
        }
        e.setCancelled(true);
        Holder h = (Holder) e.getInventory().getHolder();
        if (!(e.getWhoClicked() instanceof Player)) {
            return;
        }
        Player p = (Player) e.getWhoClicked();
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getView().getTopInventory()) {
            return;
        }
        int slot = e.getRawSlot();

        if (h.top) {
            if (slot == 48 && h.page > 0) {
                plugin.sound(p, "click");
                openTop(p, h.page - 1);
            } else if (slot == 50) {
                plugin.sound(p, "click");
                openTop(p, h.page + 1);
            } else if (slot == 49) {
                plugin.sound(p, "click");
                openMain(p);
            }
            return;
        }

        if (slot == cfg().getInt("gui.leaderboard-slot", 49)) {
            plugin.sound(p, "click");
            openTop(p, 0);
            return;
        }

        int idx = cfg().getIntegerList("gui.level-slots").indexOf(slot);
        LevelManager lm = plugin.levels();
        if (idx < 0 || idx >= lm.size()) {
            return;
        }
        PlayerData d = plugin.store().get(p);
        Level lv = lm.get(idx + 1);
        if (lv.number != d.level + 1) {
            return;   // only the next level can be clicked
        }
        if (lm.meets(p, d, lv)) {
            plugin.levelUp(p, d);
            openMain(p);
        } else {
            plugin.sound(p, "deny");
            p.closeInventory();
            plugin.sendMissing(p, lv);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
