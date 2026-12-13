package dev.ytgamerhps.raizenlevel;

import java.util.List;
import java.util.Locale;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * PlaceholderAPI placeholders:
 * %raizenlevel_level%  %raizenlevel_name%  %raizenlevel_prefix%  %raizenlevel_next%
 * %raizenlevel_votes%  %raizenlevel_playtime% (hours)  %raizenlevel_playtime_minutes%
 * %raizenlevel_progress% (0-100)  %raizenlevel_max_level%  %raizenlevel_rank%
 */
final class Papi extends PlaceholderExpansion {
    private final RaizenLevel plugin;

    Papi(RaizenLevel plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "raizenlevel";
    }

    @Override
    public String getAuthor() {
        return "YTgamerHPS";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (player == null) {
            return "";
        }
        PlayerData d = plugin.store().get(player.getUniqueId(), player.getName());
        LevelManager lm = plugin.levels();
        Level lv = lm.get(d.level);
        Level next = lm.get(d.level + 1);

        switch (params.toLowerCase(Locale.ROOT)) {
            case "level":
                return String.valueOf(d.level);
            case "name":
                return lv == null ? "" : lv.name;
            case "prefix":
                return lv == null ? "" : plugin.legacy(lv.prefix);
            case "next":
                return next == null ? "MAX" : next.name;
            case "votes":
                return String.valueOf(d.votes);
            case "playtime":
                return String.valueOf(d.minutes / 60);
            case "playtime_minutes":
                return String.valueOf(d.minutes);
            case "max_level":
                return String.valueOf(lm.size());
            case "progress":
                if (next == null) {
                    return "100";
                }
                Player online = player.getPlayer();
                return online == null ? "0" : String.valueOf((int) Math.round(lm.progress(online, d, next) * 100));
            case "rank":
                List<PlayerData> list = plugin.leaderboard();
                int idx = list.indexOf(d);
                return idx < 0 ? "-" : String.valueOf(idx + 1);
            default:
                return null;
        }
    }
}
