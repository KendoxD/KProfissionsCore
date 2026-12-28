package kendo.me.kproffesionscore.builder;

import kendo.me.kproffesionscore.KProfessionsCore;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Trava o movimento (posição) de players/entidades afetadas enquanto o
 * efeito de "deitado/ajoelhado" está ativo. Sem isso, a pose forçada via
 * packet não segura, porque o jogador continua andando normalmente por
 * baixo (o servidor não sabe que ele "deveria" estar preso).
 *
 * Só cancela a translação (x/z/y), mantendo yaw/pitch livres pra não deixar
 * a câmera travada — só o corpo fica preso no lugar.
 */
public class MovementFreezeManager implements Listener {

    private static final Map<UUID, org.bukkit.Location> frozen = new ConcurrentHashMap<>();

    public MovementFreezeManager() {
        org.bukkit.Bukkit.getPluginManager().registerEvents(this, KProfessionsCore.getInstance());
    }

    public boolean isFrozen(LivingEntity entity) {
        return frozen.containsKey(entity.getUniqueId());
    }

    /**
     * Congela a entidade por {@code ticks} ticks e então libera automaticamente.
     */
    public void freeze(LivingEntity entity, long ticks) {
        frozen.put(entity.getUniqueId(), entity.getLocation().clone());

        new BukkitRunnable() {
            @Override
            public void run() {
                unfreeze(entity);
            }
        }.runTaskLater(KProfessionsCore.getInstance(), ticks);
    }

    public void unfreeze(LivingEntity entity) {
        frozen.remove(entity.getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        org.bukkit.Location lockedAt = frozen.get(player.getUniqueId());
        if (lockedAt == null) return;

        // Deixa olhar em volta (yaw/pitch), só barra deslocamento real.
        if (event.getTo() == null) return;
        boolean movedPosition =
                lockedAt.getX() != event.getTo().getX() ||
                        lockedAt.getY() != event.getTo().getY() ||
                        lockedAt.getZ() != event.getTo().getZ();

        if (movedPosition) {
            org.bukkit.Location fixed = lockedAt.clone();
            fixed.setYaw(event.getTo().getYaw());
            fixed.setPitch(event.getTo().getPitch());
            event.setTo(fixed);
        }
    }
}
