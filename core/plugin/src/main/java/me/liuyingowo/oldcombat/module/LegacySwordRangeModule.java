package me.liuyingowo.oldcombat.module;

import me.liuyingowo.oldcombat.nms.NmsManager;
import me.liuyingowo.oldcombat.nms.adapter.NmsAdapter;
import me.liuyingowo.oldcombat.nms.bridge.LegacyPlayerBridge;
import me.liuyingowo.oldcombat.util.InventoryViews;
import me.liuyingowo.oldcombat.util.Schedulers;
import org.bukkit.Bukkit;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 1.8 melee hitbox for legacy swords.
 *
 * <p>1.8 inflated the target's bounding box by 0.1 before the attack ray trace
 * ({@code getMouseOver} / {@code expand(0.1)}). Modern swords carry no
 * {@code minecraft:attack_range} component, so a 1.8.8 fighter's held sword gets one:
 * reach {@code legacy_combat.reach-range} (3.0) and
 * {@code legacy_combat.sword-hitbox-margin} (0.1). The component is removed again when
 * the player stops being a 1.8.8 target, switches the sword away, drops it or dies.</p>
 *
 * <p>Only the main-hand sword is modified; the adapter refuses to overwrite an item that
 * already has a custom attack_range value (spears / plugin weapons).</p>
 */
public class LegacySwordRangeModule extends Module {

    public LegacySwordRangeModule(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    protected void onLoad() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Schedulers.entity(plugin, player, () -> refresh(player));
        }
    }

    @Override
    protected void onUnload() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Schedulers.runOnEntity(plugin, player, () -> sweep(player));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        scheduleRefresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        scheduleRefresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        scheduleRefresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (!legacy(player) || !NmsManager.isInstalled()) {
            return;
        }
        // 与 SwordBlockingModule 一致：不再在切槽时延迟 1 tick 重写主手槽位，
        // 避免向客户端发送多余的 SetSlot 包打断正在进行的剑格挡。
        int newSlot = event.getNewSlot();
        var inventory = player.getInventory();
        ItemStack next = inventory.getItem(newSlot);
        double marginVal = margin();
        if (marginVal <= 0.0D) {
            if (restore(next)) {
                inventory.setItem(newSlot, next);
            }
            return;
        }
        double reachVal = effectiveReach(player);
        double creativeReachVal = effectiveCreativeReach(player, reachVal);
        if (isSword(next) && NmsManager.getAdapter().applyLegacyAttackRange(next, reachVal, creativeReachVal, marginVal)) {
            inventory.setItem(newSlot, next);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player) || !legacy(player) || !NmsManager.isInstalled()) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        double marginVal = margin();
        if (marginVal <= 0.0D) {
            return;
        }
        double reachVal = effectiveReach(player);
        double creativeReachVal = effectiveCreativeReach(player, reachVal);
        if (isSword(stack) && NmsManager.getAdapter().applyLegacyAttackRange(stack, reachVal, creativeReachVal, marginVal)) {
            event.getItem().setItemStack(stack);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        boolean enabled = legacy(player);
        Inventory top = InventoryViews.getTopInventory(event);
        boolean externalContainer = InventoryViews.isExternalContainer(top, player);
        Schedulers.entityLater(plugin, player, 1L, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (externalContainer && InventoryViews.getOpenTopInventory(player) == top) {
                for (int i = 0; i < top.getSize(); i++) {
                    ItemStack item = top.getItem(i);
                    if (restore(item)) {
                        top.setItem(i, item);
                    }
                }
            }
            if (enabled && legacy(player)) {
                apply(player);
            } else {
                sweep(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        ItemStack dropped = event.getItemDrop().getItemStack();
        if (restore(dropped)) {
            event.getItemDrop().setItemStack(dropped);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        for (ItemStack drop : event.getDrops()) {
            restore(drop);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        sweep(event.getPlayer());
    }

    private void scheduleRefresh(Player player) {
        Schedulers.entityLater(plugin, player, 1L, () -> refresh(player));
    }

    /** Apply to the held sword when the player is a 1.8.8 target, otherwise strip it. */
    public void refresh(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (legacy(player)) {
            apply(player);
        } else {
            sweep(player);
        }
    }

    public void apply(Player player) {
        if (player == null || !legacy(player) || !NmsManager.isInstalled()) {
            return;
        }
        try {
            NmsAdapter adapter = NmsManager.getAdapter();
            double marginVal = margin();
            if (marginVal <= 0.0D) {
                sweep(player);
                return;
            }
            var inventory = player.getInventory();
            double reachVal = effectiveReach(player);
            double creativeReachVal = effectiveCreativeReach(player, reachVal);
            ItemStack[] storage = inventory.getStorageContents();
            for (int slot = 0; slot < storage.length; slot++) {
                ItemStack item = storage[slot];
                if (isSword(item) && adapter.applyLegacyAttackRange(item, reachVal, creativeReachVal, marginVal)) {
                    inventory.setItem(slot, item);
                }
            }
        } catch (Throwable throwable) {
            plugin.getLogger().warning("[Legacy] 应用 1.8.8 剑命中框失败("
                    + player.getName() + "): " + throwable);
        }
    }

    public void sweep(Player player) {
        if (player == null || !NmsManager.isInstalled()) {
            return;
        }
        try {
            var inventory = player.getInventory();
            ItemStack mainHand = inventory.getItemInMainHand();
            if (restore(mainHand)) {
                inventory.setItemInMainHand(mainHand);
            }
            ItemStack offHand = inventory.getItemInOffHand();
            if (restore(offHand)) {
                inventory.setItemInOffHand(offHand);
            }
            ItemStack[] storage = inventory.getStorageContents();
            boolean storageChanged = false;
            for (int slot = 0; slot < storage.length; slot++) {
                if (restore(storage[slot])) {
                    storageChanged = true;
                }
            }
            if (storageChanged) {
                inventory.setStorageContents(storage);
            }
        } catch (Throwable throwable) {
            plugin.getLogger().warning("[Legacy] 清理 1.8.8 剑命中框失败("
                    + player.getName() + "): " + throwable);
        }
    }

    private void restoreSlot(Player player, int slot) {
        if (slot < 0 || slot > 8 || !NmsManager.isInstalled()) {
            return;
        }
        try {
            var inventory = player.getInventory();
            ItemStack item = inventory.getItem(slot);
            if (restore(item)) {
                inventory.setItem(slot, item);
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean restore(ItemStack item) {
        if (!isSword(item)) {
            return false;
        }
        try {
            return NmsManager.getAdapter()
                    .restoreLegacyAttackRange(item, reach(), margin());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean legacy(Player player) {
        if (!plugin.getConfig().getBoolean("enable", true)) {
            return false;
        }
        if (LegacyPlayerBridge.per_player) {
            return LegacyPlayerBridge.isTarget(player.getUniqueId());
        }
        return plugin.getConfig().getBoolean("legacy_combat.enabled", true);
    }

    private double reach() {
        double value = plugin.getConfig().getDouble("legacy_combat.reach-range", 3.0D);
        return value <= 0.0D ? 3.0D : value;
    }

    /**
     * Follow the player's actual ENTITY_INTERACTION_RANGE (e.g. /attribute base set 5.0 or
     * ModerArena KitAttributes) so adding the 0.1 hitbox margin never clamps custom reach down to 3.0.
     */
    private double effectiveReach(Player player) {
        double fallback = reach();
        if (player == null || !NmsManager.isInstalled()) {
            return fallback;
        }
        NmsAdapter adapter = NmsManager.getAdapter();
        double value = player.getGameMode() == org.bukkit.GameMode.CREATIVE
                ? adapter.getEntityInteractionRangeBase(player)
                : adapter.getEntityInteractionRange(player);
        return value > 0.0D ? value : fallback;
    }

    private double effectiveCreativeReach(Player player, double survivalReach) {
        double desired = Math.max(5.0D, survivalReach + 2.0D);
        if (player != null && player.getGameMode() == org.bukkit.GameMode.CREATIVE && NmsManager.isInstalled()) {
            double effective = NmsManager.getAdapter().getEntityInteractionRange(player);
            if (effective > 0.0D) {
                desired = Math.max(desired, effective);
            }
        }
        return desired;
    }

    private double margin() {
        double value = plugin.getConfig()
                .getDouble("legacy_combat.sword-hitbox-margin", 0.1D);
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    private boolean isSword(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            return Tag.ITEMS_SWORDS.isTagged(item.getType());
        } catch (Throwable ignored) {
            return false;
        }
    }
}
