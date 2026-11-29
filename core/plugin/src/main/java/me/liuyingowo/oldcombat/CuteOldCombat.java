package me.liuyingowo.oldcombat;

import me.liuyingowo.oldcombat.api.CuteOldCombatAPI;
import me.liuyingowo.oldcombat.command.ReloadCommand;
import me.liuyingowo.oldcombat.loader.InstrumentOperator;
import me.liuyingowo.oldcombat.loader.NmsInjector;
import me.liuyingowo.oldcombat.loader.PatchInstaller;
import me.liuyingowo.oldcombat.module.LegacyAttributeModule;
import me.liuyingowo.oldcombat.module.ModuleLoader;
import me.liuyingowo.oldcombat.module.SwordBlockingModule;
import me.liuyingowo.oldcombat.player.LegacyPlayerManager;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.instrument.Instrumentation;

public final class CuteOldCombat extends JavaPlugin {

    private Instrumentation instrumentation;
    private ModuleLoader loader;
    private ReloadCommand oldCombatCommand;
    private LegacyPlayerManager legacyPlayerManager;

    @Override
    public void onLoad() {
        saveDefaultConfig();
        reloadConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        this.instrumentation = InstrumentOperator.getInstrumentation(getLogger());

        NmsInjector.injectIfNeeded(instrumentation, Bukkit.getServer().getClass().getClassLoader(), getLogger());
        PatchInstaller.install(instrumentation, getLogger(), getConfig());

        BridgeSync.syncKnockback(this);
        BridgeSync.syncLegacyCombat(this);
        BridgeSync.syncSound(this);
        BridgeSync.syncFishingRod(this);
    }

    @Override
    public void onEnable() {
        oldCombatCommand = new ReloadCommand(this);

        this.loader = new ModuleLoader();
        LegacyAttributeModule attributeModule = new LegacyAttributeModule(this);
        SwordBlockingModule swordBlockingModule = new SwordBlockingModule(this);
        loader.register(attributeModule);
        loader.register(swordBlockingModule);

        if (getConfig().getBoolean("enable")) {
            loader.enable(LegacyAttributeModule.class);
            loader.enable(SwordBlockingModule.class);
        }

        // All per-player combat state lives in this manager, not in the plugin main class.
        legacyPlayerManager = new LegacyPlayerManager(this, attributeModule, swordBlockingModule);
        CuteOldCombatAPI.setApi(legacyPlayerManager);

        getLogger().info("Loaded Complete.");
    }

    @Override
    public void onDisable() {
        CuteOldCombatAPI.clearApi();
        if (legacyPlayerManager != null) {
            legacyPlayerManager.shutdown();
            legacyPlayerManager = null;
        }

        PatchInstaller.uninstall(instrumentation, getLogger());

        if (oldCombatCommand != null) {
            oldCombatCommand.unregister(this);
        }
        loader.shutdown();
        loader = null;
        instrumentation = null;
    }

    public void reload() {
        saveDefaultConfig();
        reloadConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        BridgeSync.syncKnockback(this);
        BridgeSync.syncLegacyCombat(this);
        BridgeSync.syncSound(this);
        BridgeSync.syncFishingRod(this);

        if (getConfig().getBoolean("enable")) {
            if (!PatchInstaller.hasTransformer()) {
                PatchInstaller.install(instrumentation, getLogger(), getConfig());
            }

            loader.reload(LegacyAttributeModule.class);
            loader.reload(SwordBlockingModule.class);
        } else {
            PatchInstaller.uninstall(instrumentation, getLogger());

            loader.disable(LegacyAttributeModule.class);
            loader.disable(SwordBlockingModule.class);
        }
    }
}
