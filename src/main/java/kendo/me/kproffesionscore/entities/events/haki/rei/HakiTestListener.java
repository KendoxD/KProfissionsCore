package kendo.me.kproffesionscore.entities.events.haki.rei;

import kendo.me.kproffesionscore.builder.MovementFreezeManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Listener só de TESTE: qualquer player com um stick simples (sem nome,
 * sem lore, sem encantamento) na mão, ao clicar direito, dispara o efeito
 * de Haki do Rei nele mesmo.
 *
 * Registrar no onEnable do seu plugin principal:
 *   Bukkit.getPluginManager().registerEvents(new HakiTestListener(), this);
 *
 * Depois é só pegar um stick (/give @p stick) e clicar com o botão direito
 * (no ar ou num bloco).
 */
public class HakiTestListener implements Listener {

    // Uma única instância compartilhada pro teste. Se você já tem um jeito
    // de guardar singletons no seu plugin (registry, service locator etc.),
    // troque isso por aquilo.

    public HakiTestListener(JavaPlugin plugin) {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }
    private static final MovementFreezeManager FREEZE_MANAGER = new MovementFreezeManager();
    private static final ConqueorsHaki EFFECT = new ConqueorsHaki(FREEZE_MANAGER);

    private static final double TEST_RADIUS = 6.0;
    private static final int TEST_BOLT_COUNT = 8;
    private static final long COOLDOWN_MS = 3000L;

    private final Map<UUID, Long> cooldowns = new HashMap<>();

    @EventHandler
    public void onStickUse(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.STICK) return;

        // Só stick "cru" — sem nome/lore, pra não conflitar com outros
        // sticks customizados que você já use em outras features.
        if (item.hasItemMeta() && item.getItemMeta() != null && item.getItemMeta().hasDisplayName()) return;

        Player player = event.getPlayer();

        long now = System.currentTimeMillis();
        Long last = cooldowns.get(player.getUniqueId());
        if (last != null && now - last < COOLDOWN_MS) {
            player.sendMessage("§c[Haki] Aguarde antes de usar de novo (teste).");
            return;
        }
        cooldowns.put(player.getUniqueId(), now);

        event.setCancelled(true);
        player.sendMessage("§7[Haki] Efeito disparado (raio=" + TEST_RADIUS + ").");

        EFFECT.cast(player, TEST_RADIUS, TEST_BOLT_COUNT, true);
    }
}
