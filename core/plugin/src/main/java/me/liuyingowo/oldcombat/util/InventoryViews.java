package me.liuyingowo.oldcombat.util;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;

import java.lang.reflect.Method;

/**
 * Binary-compatible {@code InventoryView} access across Paper 1.20.6 (abstract class)
 * and Paper 1.21+ / 26.x (interface).
 *
 * <p>Plugin code compiled against 1.20.6 emits {@code invokevirtual} when calling
 * methods directly on {@code org.bukkit.inventory.InventoryView}, which throws
 * {@link IncompatibleClassChangeError} on 1.21+ where {@code InventoryView} became an
 * interface. Accessing {@code InventoryEvent#getInventory()} and resolving
 * {@code InventoryView#getTopInventory()} via reflection avoids that mismatch.</p>
 */
public final class InventoryViews {

    private static final Method GET_TOP_INVENTORY = resolveGetTopInventory();

    private InventoryViews() {
    }

    private static Method resolveGetTopInventory() {
        try {
            Class<?> viewClass = Class.forName("org.bukkit.inventory.InventoryView");
            return viewClass.getMethod("getTopInventory");
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Inventory getTopInventory(InventoryEvent event) {
        return event == null ? null : event.getInventory();
    }

    public static Inventory getOpenTopInventory(Player player) {
        if (player == null || GET_TOP_INVENTORY == null) {
            return null;
        }
        try {
            Object view = player.getOpenInventory();
            if (view == null) {
                return null;
            }
            return (Inventory) GET_TOP_INVENTORY.invoke(view);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isExternalContainer(Inventory top, Player player) {
        if (top == null || top.getHolder() == player) {
            return false;
        }
        InventoryType type = top.getType();
        return type != InventoryType.CRAFTING
                && type != InventoryType.CREATIVE
                && type != InventoryType.PLAYER;
    }
}
