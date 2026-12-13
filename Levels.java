package dev.ytgamerhps.raizenlevel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/** One level from config.yml. */
final class Level {
    final int number;
    final String name;
    final String prefix;
    final Material icon;
    final Map<String, Double> requirements;
    final List<String> commands;
    final List<String> description;

    Level(int number, String name, String prefix, Material icon, Map<String, Double> requirements,
          List<String> commands, List<String> description) {
        this.number = number;
        this.name = name;
        this.prefix = prefix;
        this.icon = icon;
        this.requirements = requirements;
        this.commands = commands;
        this.description = description;
    }
}

/** Something that is counted for a level up (votes, playtime, kills, any placeholder...). */
final class Criterion {
    enum Type { VOTES, PLAYTIME_HOURS, STATISTIC, PLACEHOLDER }

    final String id;
    final Type type;
    final String display;
    final String suffix;
    final Statistic statistic;
    final String placeholder;
    final Material icon;
    final int slot;
    final List<String> lore;

    Criterion(String id, Type type, String display, String suffix, Statistic statistic, String placeholder,
              Material icon, int slot, List<String> lore) {
        this.id = id;
        this.type = type;
        this.display = display;
        this.suffix = suffix;
        this.statistic = statistic;
        this.placeholder = placeholder;
        this.icon = icon;
        this.slot = slot;
        this.lore = lore;
    }

    double value(RaizenLevel plugin, Player p, PlayerData d) {
        try {
            switch (type) {
                case VOTES:
                    return d.votes;
                case PLAYTIME_HOURS:
                    return d.minutes / 60.0;
                case STATISTIC:
                    return p.getStatistic(statistic);
                case PLACEHOLDER:
                    String s = plugin.papi(p, placeholder).replace(",", "").replaceAll("[^0-9.\\-]", "");
                    return s.isEmpty() ? 0 : Double.parseDouble(s);
                default:
                    return 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }
}

/** Loads criteria and levels and checks requirements. */
final class LevelManager {
    private final RaizenLevel plugin;
    private final Map<String, Criterion> criteria = new LinkedHashMap<>();
    private final List<Level> levels = new ArrayList<>();

    LevelManager(RaizenLevel plugin) {
        this.plugin = plugin;
    }

    void load(FileConfiguration cfg) {
        criteria.clear();
        levels.clear();

        ConfigurationSection cs = cfg.getConfigurationSection("criteria");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                Criterion.Type type;
                try {
                    type = Criterion.Type.valueOf(s.getString("type", "VOTES").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Criterion '" + id + "' has an unknown type, skipped.");
                    continue;
                }
                Statistic stat = null;
                if (type == Criterion.Type.STATISTIC) {
                    try {
                        stat = Statistic.valueOf(s.getString("statistic", "PLAYER_KILLS").toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException e) {
                        plugin.getLogger().warning("Criterion '" + id + "' has an unknown statistic, skipped.");
                        continue;
                    }
                }
                Material icon = Material.matchMaterial(s.getString("icon", "PAPER"));
                if (icon == null) {
                    icon = Material.PAPER;
                }
                String key = id.toLowerCase(Locale.ROOT);
                criteria.put(key, new Criterion(key, type, s.getString("display", id), s.getString("suffix", ""),
                        stat, s.getString("placeholder", ""), icon, s.getInt("slot", -1), s.getStringList("lore")));
            }
        }

        ConfigurationSection ls = cfg.getConfigurationSection("levels");
        if (ls == null) {
            return;
        }
        List<Integer> keys = new ArrayList<>();
        for (String k : ls.getKeys(false)) {
            try {
                keys.add(Integer.parseInt(k));
            } catch (NumberFormatException ignored) {
                // not a number, skip
            }
        }
        java.util.Collections.sort(keys);
        int number = 1;
        for (int k : keys) {
            ConfigurationSection s = ls.getConfigurationSection(String.valueOf(k));
            if (s == null) {
                continue;
            }
            Material icon = Material.matchMaterial(s.getString("icon", "PAPER"));
            if (icon == null) {
                icon = Material.PAPER;
            }
            Map<String, Double> req = new LinkedHashMap<>();
            ConfigurationSection r = s.getConfigurationSection("requirements");
            if (r != null) {
                for (String rk : r.getKeys(false)) {
                    double need = r.getDouble(rk, 0);
                    String key = rk.toLowerCase(Locale.ROOT);
                    if (need <= 0) {
                        continue;
                    }
                    if (!criteria.containsKey(key)) {
                        plugin.getLogger().warning("Level " + k + " uses unknown criterion '" + rk + "', ignored.");
                        continue;
                    }
                    req.put(key, need);
                }
            }
            levels.add(new Level(number++, s.getString("name", "Level " + k), s.getString("prefix", ""), icon, req,
                    s.getStringList("rewards.commands"), s.getStringList("rewards.description")));
        }
    }

    int size() {
        return levels.size();
    }

    /** Level by number (1 based). */
    Level get(int number) {
        if (number < 1 || number > levels.size()) {
            return null;
        }
        return levels.get(number - 1);
    }

    Criterion criterion(String id) {
        return criteria.get(id);
    }

    Collection<Criterion> criteria() {
        return criteria.values();
    }

    /** Criteria that at least one level really uses. */
    Set<String> used() {
        Set<String> set = new HashSet<>();
        for (Level l : levels) {
            set.addAll(l.requirements.keySet());
        }
        return set;
    }

    boolean meets(Player p, PlayerData d, Level lv) {
        for (Map.Entry<String, Double> en : lv.requirements.entrySet()) {
            Criterion c = criteria.get(en.getKey());
            if (c == null || c.value(plugin, p, d) < en.getValue()) {
                return false;
            }
        }
        return true;
    }

    /** 0.0 - 1.0 progress towards a level. */
    double progress(Player p, PlayerData d, Level lv) {
        if (lv == null || lv.requirements.isEmpty()) {
            return 1.0;
        }
        double sum = 0;
        for (Map.Entry<String, Double> en : lv.requirements.entrySet()) {
            Criterion c = criteria.get(en.getKey());
            double v = c == null ? 0 : c.value(plugin, p, d);
            sum += Math.min(1.0, v / en.getValue());
        }
        return sum / lv.requirements.size();
    }
}
