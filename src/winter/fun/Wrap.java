package winter.fun;

import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** /wrap [player]: wrap the item in your hand as a gift (optionally only for one player). Right-click the gift to open it. */
final class Wrap implements Listener {

    private static final Material[] PAPER = {Material.GREEN_SHULKER_BOX, Material.RED_SHULKER_BOX, Material.BLUE_SHULKER_BOX,
            Material.YELLOW_SHULKER_BOX, Material.PURPLE_SHULKER_BOX, Material.WHITE_SHULKER_BOX};

    private final WinterFun plugin;
    private final NamespacedKey inside, from, to;

    Wrap(WinterFun plugin) {
        this.plugin = plugin;
        inside = new NamespacedKey(plugin, "gift-item");
        from = new NamespacedKey(plugin, "gift-from");
        to = new NamespacedKey(plugin, "gift-to");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        var cmd = plugin.getCommand("wrap");
        if (cmd != null) cmd.setExecutor((s, c, l, a) -> { if (s instanceof Player p) wrap(p, a.length > 0 ? a[0] : null); return true; });
    }

    private void wrap(Player p, String forWho) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { p.sendMessage(WinterFun.msg("Hold the item you want to wrap, then type /wrap [player].")); return; }
        if (hand.containsEnchantment(Enchantment.BINDING_CURSE)) { p.sendMessage(WinterFun.msg("Cursed items can't be wrapped.")); return; }
        byte[] data = hand.serializeAsBytes();
        ItemStack gift = new ItemStack(PAPER[Math.floorMod(p.getName().hashCode() + (int) (System.nanoTime() & 7), PAPER.length)]);
        ItemMeta m = gift.getItemMeta();
        m.displayName(Component.text("Wrapped Gift", NamedTextColor.GOLD, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("From: " + p.getName(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        if (forWho != null) lore.add(Component.text("To: " + forWho, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Right-click to open!", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        m.lore(lore);
        m.setEnchantmentGlintOverride(true);
        var pdc = m.getPersistentDataContainer();
        pdc.set(inside, PersistentDataType.BYTE_ARRAY, data);
        pdc.set(from, PersistentDataType.STRING, p.getName());
        if (forWho != null) pdc.set(to, PersistentDataType.STRING, forWho);
        gift.setItemMeta(m);
        p.getInventory().setItemInMainHand(gift);
        p.playSound(p.getLocation(), Sound.ITEM_BUNDLE_INSERT, 1f, 1f);
        p.sendMessage(WinterFun.msg("Wrapped! Give it to " + (forWho != null ? forWho : "a friend") + ". It opens with a right-click."));
    }

    private boolean isGift(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(inside, PersistentDataType.BYTE_ARRAY);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onOpen(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack h = p.getInventory().getItemInMainHand();
        if (!isGift(h)) return;
        e.setCancelled(true);
        var pdc = h.getItemMeta().getPersistentDataContainer();
        String sender = pdc.getOrDefault(from, PersistentDataType.STRING, "someone"), forWho = pdc.get(to, PersistentDataType.STRING);
        if (forWho != null && !forWho.equalsIgnoreCase(p.getName()) && !sender.equalsIgnoreCase(p.getName())) {
            p.sendMessage(WinterFun.msg("This gift is for " + forWho + ", not for you!"));
            return;
        }
        ItemStack item;
        try { item = ItemStack.deserializeBytes(pdc.get(inside, PersistentDataType.BYTE_ARRAY)); }
        catch (Exception ex) { p.sendMessage(WinterFun.msg("This gift is broken, sorry.")); return; }
        h.setAmount(h.getAmount() - 1);
        plugin.give(p, item);
        p.getWorld().spawnParticle(Particle.FIREWORK, p.getLocation().add(0, 1.5, 0), 40, 0.4, 0.4, 0.4, 0.08);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
        p.sendMessage(WinterFun.msg("A gift from " + sender + ": " + item.getAmount() + " x " + item.getType().name().toLowerCase().replace('_', ' ') + "!"));
        Player s = Bukkit.getPlayerExact(sender);
        if (s != null && !s.equals(p)) s.sendMessage(WinterFun.msg(p.getName() + " opened your gift!"));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) { if (isGift(e.getItemInHand())) e.setCancelled(true); }
}
