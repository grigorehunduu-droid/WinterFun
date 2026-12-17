package winter.fun;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Daily candy-cane hunt: every day some candy canes are hidden around spawn. Right-click one to collect it
 * (once each per player per day). Find them all for a present. /candy shows how many you found and gives hints.
 */
final class Quests implements Listener {

    private static final String FILE = "candy-canes.yml";
    private final WinterFun plugin;
    private final List<Location> spots = new ArrayList<>();
    private final List<ItemDisplay> canes = new ArrayList<>();   // same index as spots (null = not in the world right now)
    private final List<Interaction> hits = new ArrayList<>();
    private String day = "";

    Quests(WinterFun plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        var cmd = plugin.getCommand("candy");
        if (cmd != null) cmd.setExecutor((s, c, l, a) -> {
            if (a.length > 0 && a[0].equalsIgnoreCase("reset") && s.hasPermission("winterfun.admin")) { day = ""; plugin.data(FILE); hide(true); s.sendMessage(WinterFun.msg("New candy canes hidden.")); return true; }
            if (!(s instanceof Player p)) return true;
            int found = found(p.getUniqueId()).size(), total = spots.size();
            p.sendMessage(WinterFun.msg("Candy canes found today: " + found + "/" + total + ". Find them all for a present! They are hidden within "
                    + (int) radius() + " blocks of spawn."));
            if (found < total) {
                Location me = p.getLocation();
                Location best = null;
                double bd = Double.MAX_VALUE;
                List<String> f = found(p.getUniqueId());
                for (Location d : spots) {
                    if (f.contains(key(d)) || !d.getWorld().equals(me.getWorld())) continue;
                    double dd = d.distanceSquared(me);
                    if (dd < bd) { bd = dd; best = d; }
                }
                if (best != null) p.sendMessage(WinterFun.msg("Hint: the closest one is about " + (int) Math.sqrt(bd) + " blocks away" + dir(me, best) + "."));
            }
            return true;
        });
        Bukkit.getScheduler().runTaskTimer(plugin, () -> hide(false), 100L, 1200L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::sparkle, 40L, 40L);
        plugin.onStop.add(this::clear);
    }

    private double radius() { return plugin.sec("candy-canes").getDouble("radius", 120); }

    private static String key(Location l) { return l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ(); }

    private static String dir(Location from, Location to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        String ns = dz < -8 ? "north" : dz > 8 ? "south" : "", ew = dx > 8 ? "east" : dx < -8 ? "west" : "";
        String d = ns + (ns.isEmpty() || ew.isEmpty() ? "" : "-") + ew;
        return d.isEmpty() ? " (very close!)" : ", to the " + d;
    }

    private List<String> found(UUID u) { return plugin.data(FILE).getStringList("found." + day + "." + u); }

    private void hide(boolean force) {
        if (!plugin.sec("candy-canes").getBoolean("enabled", true)) return;
        String today = LocalDate.now().toString();
        if (!force && today.equals(day)) return;
        clear();
        day = today;
        YamlConfiguration y = plugin.data(FILE);
        boolean fresh = force || !today.equals(y.getString("day"));
        y.set("day", today);
        if (y.getConfigurationSection("found") != null) for (String k : y.getConfigurationSection("found").getKeys(false)) if (!k.equals(today)) y.set("found." + k, null);
        World w = Bukkit.getWorlds().get(0);
        Location c = w.getSpawnLocation();
        int n = plugin.sec("candy-canes").getInt("per-day", 8);
        java.util.Random r = new java.util.Random(today.hashCode());
        List<String> saved = new ArrayList<>(fresh ? List.of() : y.getStringList("spots"));
        for (int tries = 0; saved.size() < n && tries < n * 40; tries++) {
            double ang = r.nextDouble() * Math.PI * 2, dist = 10 + r.nextDouble() * (radius() - 10);
            int x = c.getBlockX() + (int) (Math.cos(ang) * dist), z = c.getBlockZ() + (int) (Math.sin(ang) * dist);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) w.getChunkAt(x >> 4, z >> 4);
            Block top = w.getHighestBlockAt(x, z);
            if (top.isLiquid() || top.getType() == Material.AIR) continue;
            saved.add(WinterFun.loc(top.getLocation().add(0.5, 1, 0.5)));
        }
        y.set("spots", saved);
        plugin.save(y, FILE);
        for (String s : saved) { Location l = WinterFun.loc(s); if (l != null) { spots.add(l); canes.add(null); hits.add(null); } }
        respawn();
        if (fresh && !spots.isEmpty()) WinterFun.broadcast(spots.size() + " new candy canes are hidden near spawn today! /candy for hints.");
    }

    /** Canes vanish when nobody is near (their chunk unloads): put them back when it loads again. */
    private void respawn() {
        for (int i = 0; i < spots.size(); i++) {
            Location l = spots.get(i);
            if (!l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) continue;
            if (canes.get(i) != null && canes.get(i).isValid()) continue;
            if (hits.get(i) != null) hits.get(i).remove();
            place(i, l);
        }
    }

    private void place(int i, Location l) {
        ItemDisplay d = l.getWorld().spawn(l.clone().add(0, 0.3, 0), ItemDisplay.class, e -> {
            e.setItemStack(new ItemStack(Material.RED_CANDLE));
            e.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1.2f, 1.2f, 1.2f), new AxisAngle4f()));
            e.setBillboard(org.bukkit.entity.Display.Billboard.VERTICAL);
            e.setGlowing(true);
            e.setGlowColorOverride(org.bukkit.Color.RED);
            e.setPersistent(false);
        });
        Interaction hit = l.getWorld().spawn(l, Interaction.class, e -> { e.setInteractionWidth(0.9f); e.setInteractionHeight(1.1f); e.setPersistent(false); });
        canes.set(i, d);
        hits.set(i, hit);
    }

    private void sparkle() {
        respawn();
        for (ItemDisplay d : canes) if (d != null && d.isValid() && !d.getLocation().getNearbyPlayers(16).isEmpty())
            d.getWorld().spawnParticle(Particle.DUST, d.getLocation().add(0, 0.5, 0), 3, 0.2, 0.3, 0.2, new Particle.DustOptions(org.bukkit.Color.WHITE, 1f));
    }

    @EventHandler
    public void onClick(PlayerInteractEntityEvent e) {
        int i = hits.indexOf(e.getRightClicked());
        if (i < 0 || e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) { if (i >= 0) e.setCancelled(true); return; }
        if (i < 0) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        YamlConfiguration y = plugin.data(FILE);
        String path = "found." + day + "." + p.getUniqueId(), k = key(spots.get(i));
        List<String> f = new ArrayList<>(y.getStringList(path));
        if (f.contains(k)) { p.sendActionBar(Component.text("You already found this one today.", NamedTextColor.GRAY)); return; }
        f.add(k);
        y.set(path, f);
        plugin.save(y, FILE);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, spots.get(i), 15, 0.3, 0.3, 0.3);
        plugin.give(p, new ItemStack(Material.COOKIE, 2));
        int total = spots.size();
        p.sendMessage(WinterFun.msg("Candy cane " + f.size() + "/" + total + " found!"));
        if (f.size() >= total) {
            plugin.give(p, plugin.present(plugin.sec("candy-canes").getInt("presents-for-all", 2)));
            WinterFun.broadcast(p.getName() + " found all " + total + " candy canes today and got presents!");
        }
        if (ThreadLocalRandom.current().nextInt(10) == 0) { plugin.give(p, plugin.present(1)); p.sendMessage(WinterFun.msg("Lucky! A bonus present.")); }
    }

    private void clear() {
        for (ItemDisplay d : canes) if (d != null) d.remove();
        for (Interaction h : hits) if (h != null) h.remove();
        spots.clear();
        canes.clear();
        hits.clear();
    }
}
