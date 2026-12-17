package winter.fun;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowman;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;

/** /pet: your own little snow golem that follows you and throws snowballs at monsters near you. */
final class Pets implements Listener {

    private final WinterFun plugin;
    private final NamespacedKey key;
    private final Map<UUID, Snowman> pets = new HashMap<>();

    Pets(WinterFun plugin) {
        this.plugin = plugin;
        key = new NamespacedKey(plugin, "pet-owner");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        var cmd = plugin.getCommand("pet");
        if (cmd != null) cmd.setExecutor((s, c, l, a) -> {
            if (!(s instanceof Player p)) return true;
            Snowman old = pets.remove(p.getUniqueId());
            if (old != null) { old.remove(); p.sendMessage(WinterFun.msg("Your snow golem went home. /pet to call it again.")); return true; }
            String name = a.length > 0 ? String.join(" ", a) : p.getName() + "'s Frosty";
            if (name.length() > 24) name = name.substring(0, 24);
            String nm = name;
            Snowman sm = p.getWorld().spawn(p.getLocation(), Snowman.class, e -> {
                e.customName(Component.text(nm, NamedTextColor.AQUA));
                e.setCustomNameVisible(true);
                e.setDerp(false);
                e.setPersistent(false);
                e.setRemoveWhenFarAway(false);
                e.getPersistentDataContainer().set(key, PersistentDataType.STRING, p.getUniqueId().toString());
            });
            pets.put(p.getUniqueId(), sm);
            p.sendMessage(WinterFun.msg("Your snow golem " + nm + " is here! It follows you and throws snowballs at monsters. /pet again to send it home."));
            return true;
        });
        Bukkit.getScheduler().runTaskTimer(plugin, this::follow, 10L, 10L);
        plugin.onStop.add(() -> { pets.values().forEach(Entity::remove); pets.clear(); });
    }

    private void follow() {
        for (var it = pets.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Player p = Bukkit.getPlayer(en.getKey());
            Snowman s = en.getValue();
            if (p == null || !s.isValid()) { s.remove(); it.remove(); continue; }
            Location pl = p.getLocation();
            if (!s.getWorld().equals(p.getWorld()) || s.getLocation().distanceSquared(pl) > 30 * 30) { s.teleport(pl); continue; }
            LivingEntity t = s.getTarget();
            if (t == null || !t.isValid()) {
                LivingEntity best = null;
                double bd = 12 * 12;
                for (Entity e : p.getNearbyEntities(12, 6, 12)) if (e instanceof Enemy && e instanceof LivingEntity le && !le.isDead()) {
                    double d = e.getLocation().distanceSquared(pl);
                    if (d < bd) { bd = d; best = le; }
                }
                if (best != null) s.setTarget(best);
            }
            if (s.getLocation().distanceSquared(pl) > 5 * 5) s.getPathfinder().moveTo(pl, 1.3);
        }
    }

    private boolean isPet(Entity e) { return e instanceof Snowman s && s.getPersistentDataContainer().has(key, PersistentDataType.STRING); }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        // the pet never targets players; monsters ignore it
        if (isPet(e.getEntity()) && e.getTarget() instanceof Player) e.setCancelled(true);
        if (e.getTarget() != null && isPet(e.getTarget())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHurt(org.bukkit.event.entity.EntityDamageEvent e) {
        if (isPet(e.getEntity())) e.setCancelled(true); // pets can't be hurt
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { Snowman s = pets.remove(e.getPlayer().getUniqueId()); if (s != null) s.remove(); }
}
