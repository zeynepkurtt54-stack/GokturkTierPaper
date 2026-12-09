package com.gokturk.tier;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class GokturkTierPlugin extends JavaPlugin implements Listener {

    private static final List<String> TIER_ORDER = Arrays.asList(
            "LT5", "HT5", "LT4", "HT4", "LT3", "HT3", "LT2", "HT2", "LT1", "HT1"
    );

    private final Map<String, Integer> tierKills = new LinkedHashMap<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, String> playerTier = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadTierRequirements();
        loadPlayerData();
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        savePlayerData();
    }

    private void loadTierRequirements() {
        FileConfiguration cfg = getConfig();
        int defaultReq = 10;
        for (String rank : TIER_ORDER) {
            cfg.addDefault("tiers." + rank + ".kills", defaultReq);
            tierKills.put(rank, cfg.getInt("tiers." + rank + ".kills", defaultReq));
            defaultReq += 10;
        }
        cfg.options().copyDefaults(true);
        saveConfig();
    }

    private void loadPlayerData() {
        FileConfiguration cfg = getConfig();
        if (!cfg.isConfigurationSection("players")) return;
        for (String uuidStr : cfg.getConfigurationSection("players").getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidStr);
                kills.put(uuid, cfg.getInt("players." + uuidStr + ".kills", 0));
                String rank = cfg.getString("players." + uuidStr + ".tier", "NONE");
                playerTier.put(uuid, "NONE".equalsIgnoreCase(rank) ? null : rank.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void savePlayerData() {
        FileConfiguration cfg = getConfig();
        cfg.set("players", null);
        Set<UUID> allIds = new HashSet<>();
        allIds.addAll(kills.keySet());
        allIds.addAll(playerTier.keySet());

        for (UUID uuid : allIds) {
            String path = "players." + uuid;
            cfg.set(path + ".kills", kills.getOrDefault(uuid, 0));
            String rank = playerTier.get(uuid);
            cfg.set(path + ".tier", rank == null ? "NONE" : rank);
        }
        saveConfig();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        kills.putIfAbsent(id, 0);
        playerTier.putIfAbsent(id, null);
    }

    @EventHandler
    public void onPlayerKill(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;

        UUID killerId = killer.getUniqueId();
        int newKills = kills.getOrDefault(killerId, 0) + 1;
        kills.put(killerId, newKills);

        checkAutoPromotion(killer, newKills);
    }

    private void checkAutoPromotion(Player player, int currentKills) {
        UUID id = player.getUniqueId();
        String currentTier = playerTier.get(id);
        int startIndex = currentTier == null ? 0 : TIER_ORDER.indexOf(currentTier) + 1;

        for (int i = startIndex; i < TIER_ORDER.size(); i++) {
            String candidate = TIER_ORDER.get(i);
            int req = tierKills.getOrDefault(candidate, Integer.MAX_VALUE);
            if (currentKills >= req) {
                promotePlayer(player, candidate);
            } else {
                break;
            }
        }
    }

    private void promotePlayer(Player player, String newTier) {
        UUID id = player.getUniqueId();
        String oldTier = playerTier.get(id);
        String oldLabel = (oldTier == null) ? "Tier Yok" : oldTier;

        playerTier.put(id, newTier);
        savePlayerData();

        player.sendMessage("§6§lTIER ATLADIN! §e" + oldLabel + ">>" + newTier);
        player.sendTitle("§a§l" + oldLabel + ">>" + newTier, "§eYeni tierin hayirli olsun!", 10, 40, 10);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
        spawnPersonalFirework(player);
    }

    private void spawnPersonalFirework(Player target) {
        Firework fw = (Firework) target.getWorld().spawnEntity(target.getLocation().add(0, 1, 0), EntityType.FIREWORK_ROCKET);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.setPower(1);
        meta.addEffect(FireworkEffect.builder()
                .with(FireworkEffect.Type.BALL_LARGE)
                .withColor(Color.RED, Color.WHITE)
                .withFade(Color.YELLOW)
                .flicker(true)
                .trail(true)
                .build());
        fw.setFireworkMeta(meta);

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(target)) {
                online.hideEntity(this, fw);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmdName = command.getName().toLowerCase(Locale.ROOT);

        if (cmdName.equals("tier")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("Bu komut sadece oyuncular icindir.");
                return true;
            }
            Player player = (Player) sender;
            UUID id = player.getUniqueId();
            int currentKills = kills.getOrDefault(id, 0);
            String currentTier = playerTier.get(id);

            player.sendMessage("§8§m----------------------------------------");
            player.sendMessage("§6§lTIER SIRALAMASI §7(Kill: §e" + currentKills + "§7 | Mevcut: §a" + (currentTier == null ? "Tier Yok" : currentTier) + "§7)");

            int index = 1;
            for (String rank : TIER_ORDER) {
                int req = tierKills.getOrDefault(rank, 0);
                boolean unlocked = currentKills >= req || (currentTier != null && TIER_ORDER.indexOf(currentTier) >= TIER_ORDER.indexOf(rank));
                String status = unlocked ? "§a✔ Acik" : "§c✘ " + currentKills + "/" + req + " Kill";
                player.sendMessage("§e" + index + ". §f" + rank + " §7- §6" + req + " Kill §8(" + status + "§8)");
                index++;
            }
            player.sendMessage("§8§m----------------------------------------");
            return true;
        }

        if (cmdName.equals("tierver")) {
            if (!sender.isOp()) {
                sender.sendMessage("§cBu komutu sadece OP yetkisine sahip kisiler kullanabilir.");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage("§cKullanim: /tierver <oyuncu> <rank>");
                return true;
            }

            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cOyuncu bulunamadi veya oyunda degil.");
                return true;
            }

            String rank = args[1].toUpperCase(Locale.ROOT);
            if (!TIER_ORDER.contains(rank)) {
                sender.sendMessage("§cGecersiz rank! Gecerli ranklar: LT5, HT5, LT4, HT4, LT3, HT3, LT2, HT2, LT1, HT1");
                return true;
            }

            promotePlayer(target, rank);
            sender.sendMessage("§a" + target.getName() + " adli oyuncuya §e" + rank + " §atieri verildi.");
            return true;
        }

        return false;
    }
    }
              
