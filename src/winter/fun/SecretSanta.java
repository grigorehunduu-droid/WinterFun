package winter.fun;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * /secretsanta give: put a gift in the box. On Christmas Day (Dec 25) everyone who gave gets someone else's gift.
 * Admins: /secretsanta deal to hand them out now.
 */
final class SecretSanta implements Listener {

    private static final String FILE = "secret-santa.yml";
    private final WinterFun plugin;

    private static final class Box implements InventoryHolder {
        final UUID owner;
        Inventory inv;
        Box(UUID owner) { this.owner = owner; }
        @Override public Inventory getInventory() { return inv; }
    }

    SecretSanta(WinterFun plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        var cmd = plugin.getCommand("secretsanta");
        if (cmd != null) {
            cmd.setExecutor((s, c, l, a) -> { command(s, a); return true; });
            cmd.setTabCompleter((s, c, l, a) -> a.length == 1 ? List.of("give", "status", "deal").stream().filter(x -> x.startsWith(a[0].toLowerCase())).toList() : List.of());
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::check, 600L, 1200L);
    }

    private void command(org.bukkit.command.CommandSender s, String[] a) {
        String sub = a.length == 0 ? "give" : a[0].toLowerCase();
        YamlConfiguration y = plugin.data(FILE);
        switch (sub) {
            case "status" -> {
                int n = y.getConfigurationSection("gifts") == null ? 0 : y.getConfigurationSection("gifts").getKeys(false).size();
                s.sendMessage(WinterFun.msg(n + " players put a gift in. Gifts are handed out on December 25" + (y.getBoolean("dealt") ? " (already done this year)." : ".")));
            }
            case "deal" -> {
                if (!s.hasPermission("winterfun.admin")) { s.sendMessage(WinterFun.msg("Only admins can do that.")); return; }
                s.sendMessage(WinterFun.msg(deal() ? "Secret Santa gifts handed out!" : "Need at least 2 players with gifts."));
            }
            default -> {
                if (!(s instanceof Player p)) { s.sendMessage("Players only."); return; }
                if (y.getBoolean("dealt")) { p.sendMessage(WinterFun.msg("Secret Santa is over for this year.")); return; }
                Box b = new Box(p.getUniqueId());
                b.inv = Bukkit.createInventory(b, 27, Component.text("Your Secret Santa gift", NamedTextColor.DARK_RED));
                List<?> old = y.getList("gifts." + p.getUniqueId());
                if (old != null) for (Object o : old) if (o instanceof ItemStack it) b.inv.addItem(it);
                p.openInventory(b.inv);
                p.sendMessage(WinterFun.msg("Put your gift in the box and close it. On December 25 someone random gets it - and you get someone else's!"));
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Box b)) return;
        YamlConfiguration y = plugin.data(FILE);
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : e.getInventory().getContents()) if (it != null && !it.getType().isAir()) items.add(it);
        y.set("gifts." + b.owner, items.isEmpty() ? null : items);
        if (!items.isEmpty()) y.set("names." + b.owner, e.getPlayer().getName());
        plugin.save(y, FILE);
        e.getPlayer().sendMessage(WinterFun.msg(items.isEmpty() ? "Your gift box is empty - you are not in Secret Santa." : "Gift saved (" + items.size() + " stacks). Wait for Christmas!"));
    }

    private void check() {
        LocalDate d = LocalDate.now();
        int day = plugin.sec("secret-santa").getInt("day", 25);
        if (d.getMonthValue() == 12 && d.getDayOfMonth() >= day && !plugin.data(FILE).getBoolean("dealt")) deal();
    }

    /** Everyone gets one gift that is not their own (shuffled in a circle). */
    private boolean deal() {
        YamlConfiguration y = plugin.data(FILE);
        var gs = y.getConfigurationSection("gifts");
        if (gs == null || gs.getKeys(false).size() < 2) return false;
        List<String> givers = new ArrayList<>(gs.getKeys(false));
        Collections.shuffle(givers);
        Map<String, String> to = new HashMap<>();
        for (int i = 0; i < givers.size(); i++) to.put(givers.get((i + 1) % givers.size()), givers.get(i)); // receiver -> giver
        for (var en : to.entrySet()) {
            y.set("inbox." + en.getKey(), y.getList("gifts." + en.getValue()));
            y.set("from." + en.getKey(), y.getString("names." + en.getValue(), "someone"));
        }
        y.set("dealt", true);
        plugin.save(y, FILE);
        WinterFun.broadcast("Merry Christmas! The Secret Santa gifts are here - " + givers.size() + " players get a gift (log in to get yours).");
        for (Player p : Bukkit.getOnlinePlayers()) deliver(p);
        return true;
    }

    private void deliver(Player p) {
        YamlConfiguration y = plugin.data(FILE);
        List<?> items = y.getList("inbox." + p.getUniqueId());
        if (items == null || items.isEmpty()) return;
        for (Object o : items) if (o instanceof ItemStack it) plugin.give(p, it);
        p.sendMessage(WinterFun.msg("Your Secret Santa was " + y.getString("from." + p.getUniqueId(), "someone") + "! Your gift is in your inventory."));
        y.set("inbox." + p.getUniqueId(), null);
        plugin.save(y, FILE);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) deliver(p); }, 80L);
    }
}
