package winter.fun;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Winter Wonderland fun: snowball fights, Santa's sleigh, Secret Santa, ice races, daily candy-cane quests,
 * snow golem pets, a welcome tour, chest shops, /farm (keep a farm loaded) and a nightly world backup.
 */
public final class WinterFun extends JavaPlugin implements Listener {

    NamespacedKey presentKey;
    final List<Runnable> onStop = new ArrayList<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        presentKey = new NamespacedKey(this, "present");
        getServer().getPluginManager().registerEvents(this, this);
        new SnowFight(this);
        new Santa(this);
        new SecretSanta(this);
        new IceRace(this);
        new Quests(this);
        new Pets(this);
        new Tour(this);
        new Shops(this);
        new Farms(this);
        new Backups(this);
        new NewYear(this);
        new Wrap(this);
        getLogger().info("Winter fun is ready.");
    }

    @Override
    public void onDisable() {
        for (Runnable r : onStop) try { r.run(); } catch (Throwable t) { getLogger().warning("stop: " + t); }
    }

    ConfigurationSection sec(String name) {
        ConfigurationSection s = getConfig().getConfigurationSection(name);
        return s != null ? s : getConfig().createSection(name);
    }

    YamlConfiguration data(String file) { return YamlConfiguration.loadConfiguration(new File(getDataFolder(), file)); }

    void save(YamlConfiguration y, String file) {
        try { y.save(new File(getDataFolder(), file)); } catch (Exception ex) { getLogger().warning("could not save " + file + ": " + ex.getMessage()); }
    }

    static Component msg(String text) {
        return Component.text("[Winter] ", NamedTextColor.AQUA).append(Component.text(text, NamedTextColor.WHITE));
    }

    static String loc(Location l) {
        return l.getWorld().getName() + "," + l.getX() + "," + l.getY() + "," + l.getZ() + "," + l.getYaw() + "," + l.getPitch();
    }

    static Location loc(String s) {
        if (s == null) return null;
        String[] a = s.split(",");
        if (a.length < 4) return null;
        World w = Bukkit.getWorld(a[0]);
        if (w == null) return null;
        try {
            Location l = new Location(w, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]));
            if (a.length >= 6) { l.setYaw(Float.parseFloat(a[4])); l.setPitch(Float.parseFloat(a[5])); }
            return l;
        } catch (NumberFormatException ex) { return null; }
    }

    // ================================================================ presents (rewards for everything)

    /** A wrapped Christmas present: right-click to open, you get a random gift. */
    ItemStack present(int n) {
        ItemStack it = new ItemStack(Material.RED_SHULKER_BOX, Math.max(1, n));
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text("Christmas Present", NamedTextColor.RED, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(Component.text("Right-click to open!", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false)));
        m.setEnchantmentGlintOverride(true);
        m.getPersistentDataContainer().set(presentKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    boolean isPresent(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(presentKey, PersistentDataType.BYTE);
    }

    void give(Player p, ItemStack it) {
        for (ItemStack left : p.getInventory().addItem(it).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
    }

    @EventHandler
    public void onOpen(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack h = p.getInventory().getItemInMainHand();
        if (!isPresent(h)) return;
        e.setCancelled(true);
        h.setAmount(h.getAmount() - 1);
        ItemStack gift = randomGift();
        give(p, gift);
        p.getWorld().spawnParticle(Particle.FIREWORK, p.getLocation().add(0, 1.5, 0), 40, 0.4, 0.4, 0.4, 0.08);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.6f);
        p.sendMessage(msg("You opened a present: " + gift.getAmount() + " x " + gift.getType().name().toLowerCase().replace('_', ' ') + "!"));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlacePresent(BlockPlaceEvent e) { if (isPresent(e.getItemInHand())) e.setCancelled(true); }

    ItemStack randomGift() {
        List<String> list = getConfig().getStringList("presents.gifts");
        if (list.isEmpty()) list = List.of("DIAMOND:3", "COOKIE:16", "GOLDEN_APPLE:2", "EMERALD:8", "EXPERIENCE_BOTTLE:16", "IRON_INGOT:16", "CAKE:1");
        String pick = list.get(ThreadLocalRandom.current().nextInt(list.size()));
        String[] a = pick.split(":");
        Material m = Material.matchMaterial(a[0]);
        int n = 1;
        try { if (a.length > 1) n = Integer.parseInt(a[1]); } catch (NumberFormatException ignored) { }
        return new ItemStack(m == null ? Material.COOKIE : m, Math.max(1, n));
    }

    static void broadcast(String text) { Bukkit.broadcast(msg(text)); }
}
