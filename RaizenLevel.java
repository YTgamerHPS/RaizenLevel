package dev.ytgamerhps.raizenlevel;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class RaizenLevel extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    static final MiniMessage MM = MiniMessage.miniMessage();

    private PlayerStore store;
    private LevelManager levels;
    private Gui gui;
    private boolean autoLevel = true;
    private boolean papiPresent = false;
    private final Set<String> ignoredWorlds = new HashSet<>();

    PlayerStore store() { return store; }
    LevelManager levels() { return levels; }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        store = new PlayerStore(this);
        store.load();
        levels = new LevelManager(this);
        gui = new Gui(this);
        applyConfig();

        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(gui, this);
        hookVotifier();
        if (papiPresent) {
            new Papi(this).register();
            getLogger().info("PlaceholderAPI found: %raizenlevel_...% placeholders are ready.");
        }

        getCommand("levels").setExecutor(this);
        getCommand("levels").setTabCompleter(this);
        getCommand("raizenlevel").setExecutor(this);
        getCommand("raizenlevel").setTabCompleter(this);

        getServer().getScheduler().runTaskTimer(this, this::tickPlaytime, 1200L, 1200L);   // every minute
        getServer().getScheduler().runTaskTimer(this, () -> store.save(), 6000L, 6000L);   // save every 5 minutes
    }

    @Override
    public void onDisable() {
        if (store != null) {
            store.save();
        }
    }

    // ------------------------------------------------------------------ config / helpers

    void applyConfig() {
        reloadConfig();
        levels.load(getConfig());
        autoLevel = getConfig().getBoolean("auto-level-up", true);
        ignoredWorlds.clear();
        for (String w : getConfig().getStringList("playtime.ignored-worlds")) {
            ignoredWorlds.add(w.toLowerCase(Locale.ROOT));
        }
        papiPresent = getServer().getPluginManager().getPlugin("PlaceholderAPI") != null;
        for (PlayerData d : store.all()) {
            clamp(d);
        }
    }

    private void clamp(PlayerData d) {
        d.level = Math.max(1, Math.min(d.level, Math.max(1, levels.size())));
    }

    String fmt(String s, String... kv) {
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace(kv[i], kv[i + 1]);
        }
        return s;
    }

    Component comp(String s) {
        return MM.deserialize(s);
    }

    String msg(String key) {
        return getConfig().getString(key, key);
    }

    void send(CommandSender to, String key, String... kv) {
        to.sendMessage(comp(fmt(msg(key), kv)));
    }

    String legacy(String mini) {
        return LegacyComponentSerializer.legacySection().serialize(MM.deserialize(mini));
    }

    void sound(Player p, String key) {
        String s = getConfig().getString("sounds." + key, "");
        if (s != null && !s.isEmpty()) {
            p.playSound(p.getLocation(), s, 1f, 1f);
        }
    }

    /** Resolve PlaceholderAPI placeholders (only used by PLACEHOLDER criteria). */
    String papi(Player p, String text) {
        if (!papiPresent) {
            return text;
        }
        try {
            Class<?> c = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            Method m = c.getMethod("setPlaceholders", Player.class, String.class);
            return (String) m.invoke(null, p, text);
        } catch (Exception e) {
            return text;
        }
    }

    List<PlayerData> leaderboard() {
        List<PlayerData> list = new ArrayList<>(store.all());
        String sort = getConfig().getString("leaderboard.sort", "LEVEL").toUpperCase(Locale.ROOT);
        Comparator<PlayerData> cmp;
        switch (sort) {
            case "VOTES":
                cmp = Comparator.comparingInt((PlayerData d) -> d.votes).reversed();
                break;
            case "PLAYTIME":
                cmp = Comparator.comparingLong((PlayerData d) -> d.minutes).reversed();
                break;
            default:
                cmp = Comparator.comparingInt((PlayerData d) -> d.level)
                        .thenComparingInt((PlayerData d) -> d.votes)
                        .thenComparingLong((PlayerData d) -> d.minutes)
                        .reversed();
        }
        list.sort(cmp);
        return list;
    }

    // ------------------------------------------------------------------ levelling

    void tryAutoLevel(Player p) {
        if (!autoLevel) {
            return;
        }
        PlayerData d = store.get(p);
        while (d.level < levels.size() && levels.meets(p, d, levels.get(d.level + 1))) {
            levelUp(p, d);
        }
    }

    void levelUp(Player p, PlayerData d) {
        if (d.level >= levels.size()) {
            return;
        }
        d.level++;
        Level lv = levels.get(d.level);
        String[] kv = {"%player%", p.getName(), "%level%", String.valueOf(lv.number), "%name%", lv.name,
                "%prefix%", lv.prefix};

        for (String cmd : lv.commands) {
            String c = cmd.startsWith("/") ? cmd.substring(1) : cmd;
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), fmt(c, kv));
        }
        p.sendMessage(comp(fmt(msg("messages.level-up"), kv)));

        if (getConfig().getBoolean("level-up.title.enabled", true)) {
            p.showTitle(Title.title(comp(fmt(msg("level-up.title.title"), kv)),
                    comp(fmt(msg("level-up.title.subtitle"), kv))));
        }
        sound(p, "level-up");
        if (getConfig().getBoolean("level-up.broadcast.enabled", true)) {
            Bukkit.broadcast(comp(fmt(msg("level-up.broadcast.message"), kv)));
        }
    }

    void sendMissing(Player p, Level lv) {
        PlayerData d = store.get(p);
        send(p, "messages.missing-header", "%name%", lv.name);
        for (Map.Entry<String, Double> en : lv.requirements.entrySet()) {
            Criterion c = levels.criterion(en.getKey());
            if (c == null) {
                continue;
            }
            double v = c.value(this, p, d);
            if (v < en.getValue()) {
                send(p, "messages.missing-line", "%display%", c.display, "%current%", Gui.num(v) + c.suffix,
                        "%need%", Gui.num(en.getValue()) + c.suffix);
            }
        }
    }

    private void tickPlaytime() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (ignoredWorlds.contains(p.getWorld().getName().toLowerCase(Locale.ROOT))) {
                continue;
            }
            store.get(p).minutes++;
            tryAutoLevel(p);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        PlayerData d = store.get(p);
        d.name = p.getName();
        clamp(d);
        tryAutoLevel(p);
    }

    // ------------------------------------------------------------------ votes (Votifier)

    @SuppressWarnings("unchecked")
    private void hookVotifier() {
        Plugin v = getServer().getPluginManager().getPlugin("Votifier");
        if (v == null) {
            v = getServer().getPluginManager().getPlugin("NuVotifier");
        }
        if (v == null) {
            getLogger().warning("Votifier not found. Votes will only count with /raizenlevel addvotes.");
            return;
        }
        try {
            Class<? extends Event> evt = (Class<? extends Event>) Class
                    .forName("com.vexsoftware.votifier.model.VotifierEvent").asSubclass(Event.class);
            getServer().getPluginManager().registerEvent(evt, this, EventPriority.NORMAL,
                    (listener, event) -> handleVote(event), this);
            getLogger().info("Hooked into Votifier. Votes are counted automatically.");
        } catch (Throwable t) {
            getLogger().warning("Could not hook Votifier: " + t.getMessage());
        }
    }

    private void handleVote(Event event) {
        try {
            Object vote = event.getClass().getMethod("getVote").invoke(event);
            String user = (String) vote.getClass().getMethod("getUsername").invoke(vote);
            getServer().getScheduler().runTask(this, () -> registerVote(user));
        } catch (Exception e) {
            getLogger().warning("Could not read vote: " + e.getMessage());
        }
    }

    void registerVote(String name) {
        PlayerData d = store.findByName(name);
        if (d == null) {
            OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(name);
            if (op == null) {
                getLogger().warning("Vote from unknown player '" + name + "' ignored.");
                return;
            }
            d = store.get(op.getUniqueId(), name);
        }
        d.votes++;
        Player p = Bukkit.getPlayer(d.uuid);
        if (p != null) {
            send(p, "messages.vote-counted", "%votes%", String.valueOf(d.votes));
            tryAutoLevel(p);
        }
    }

    // ------------------------------------------------------------------ commands

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equalsIgnoreCase("levels")) {
            if (!(s instanceof Player)) {
                s.sendMessage("Only players can use this.");
                return true;
            }
            Player p = (Player) s;
            if (a.length > 0 && (a[0].equalsIgnoreCase("top") || a[0].equalsIgnoreCase("leaderboard"))) {
                gui.openTop(p, 0);
            } else {
                gui.openMain(p);
            }
            return true;
        }

        if (!s.hasPermission("raizenlevel.admin")) {
            send(s, "messages.no-permission");
            return true;
        }
        if (a.length == 0) {
            send(s, "messages.usage");
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            applyConfig();
            send(s, "messages.reloaded");
            return true;
        }
        if (a.length < 2) {
            send(s, "messages.usage");
            return true;
        }
        PlayerData d = store.findByName(a[1]);
        if (d == null) {
            send(s, "messages.unknown-player", "%player%", a[1]);
            return true;
        }
        Player online = Bukkit.getPlayer(d.uuid);
        if (sub.equals("info")) {
            Level lv = levels.get(d.level);
            s.sendMessage(comp("<gold>" + d.name + "<gray>: level <white>" + d.level + " (" + (lv == null ? "?" : lv.name)
                    + ")<gray>, votes <white>" + d.votes + "<gray>, playtime <white>" + Gui.num(d.minutes / 60.0) + "h"));
            return true;
        }
        if (a.length < 3) {
            send(s, "messages.usage");
            return true;
        }
        int n;
        try {
            n = Integer.parseInt(a[2]);
        } catch (NumberFormatException e) {
            send(s, "messages.usage");
            return true;
        }
        switch (sub) {
            case "setlevel":
                d.level = n;
                clamp(d);
                break;
            case "addvotes":
                d.votes = Math.max(0, d.votes + n);
                break;
            case "setvotes":
                d.votes = Math.max(0, n);
                break;
            default:
                send(s, "messages.usage");
                return true;
        }
        if (online != null) {
            tryAutoLevel(online);
        }
        send(s, "messages.done", "%player%", d.name);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (cmd.getName().equalsIgnoreCase("levels")) {
            if (a.length == 1) {
                out.add("top");
            }
            return out;
        }
        if (a.length == 1) {
            for (String x : new String[]{"reload", "info", "setlevel", "addvotes", "setvotes"}) {
                if (x.startsWith(a[0].toLowerCase(Locale.ROOT))) {
                    out.add(x);
                }
            }
        } else if (a.length == 2) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(a[1].toLowerCase(Locale.ROOT))) {
                    out.add(p.getName());
                }
            }
        }
        return out;
    }
}
