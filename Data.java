package dev.ytgamerhps.raizenlevel;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/** Saved data of one player. */
final class PlayerData {
    final UUID uuid;
    String name;
    int level = 1;
    int votes = 0;
    long minutes = 0;

    PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }
}

/** All player data, saved in plugins/RaizenLevel/data.yml. */
final class PlayerStore {
    private final RaizenLevel plugin;
    private final File file;
    private final Map<UUID, PlayerData> map = new ConcurrentHashMap<>();

    PlayerStore(RaizenLevel plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    void load() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection s = y.getConfigurationSection("players");
        if (s == null) {
            return;
        }
        for (String k : s.getKeys(false)) {
            try {
                UUID id = UUID.fromString(k);
                PlayerData d = new PlayerData(id, s.getString(k + ".name", "?"));
                d.level = Math.max(1, s.getInt(k + ".level", 1));
                d.votes = s.getInt(k + ".votes", 0);
                d.minutes = s.getLong(k + ".minutes", 0L);
                map.put(id, d);
            } catch (IllegalArgumentException ignored) {
                // bad uuid in file, skip
            }
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (PlayerData d : map.values()) {
            String b = "players." + d.uuid + ".";
            y.set(b + "name", d.name);
            y.set(b + "level", d.level);
            y.set(b + "votes", d.votes);
            y.set(b + "minutes", d.minutes);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save data.yml: " + e.getMessage());
        }
    }

    PlayerData get(UUID id, String name) {
        return map.computeIfAbsent(id, k -> new PlayerData(k, name == null ? "?" : name));
    }

    PlayerData get(Player p) {
        return get(p.getUniqueId(), p.getName());
    }

    PlayerData findByName(String name) {
        for (PlayerData d : map.values()) {
            if (d.name != null && d.name.equalsIgnoreCase(name)) {
                return d;
            }
        }
        return null;
    }

    Collection<PlayerData> all() {
        return map.values();
    }
}
