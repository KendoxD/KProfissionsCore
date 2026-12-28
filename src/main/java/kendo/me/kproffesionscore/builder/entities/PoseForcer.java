package kendo.me.kproffesionscore.builder.entities;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.utility.MinecraftReflection;
import com.comphenix.protocol.wrappers.EnumWrappers;
import com.comphenix.protocol.wrappers.WrappedDataWatcher;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * Falsifica a "Pose" de uma entidade viva via packet de metadata, sem
 * precisar de cama / sem realmente colocar a entidade pra dormir.
 *
 * IMPORTANTE: o índice do watcher pra "Pose" (campo enum EntityPose de
 * LivingEntity) MUDA entre versões do Minecraft, porque novos campos foram
 * adicionados na frente dele em updates recentes. O valor abaixo (6) é o
 * usado nas versões 1.14 até ~1.19; se você estiver em outra versão,
 * confira no NMS (classe Entity/LivingEntity, DataWatcher registration)
 * ou testa e ajusta esse número.
 */
public class PoseForcer {

    // TODO: ajustar conforme a versão do servidor (ver comentário da classe)
    private static final int POSE_METADATA_INDEX = 6;

    // Classe real net.minecraft.server.vX_XX_RX.EntityPose, resolvida via
    // reflection do ProtocolLib (funciona em qualquer versão suportada).
    @SuppressWarnings("unchecked")
    private static final Class<? extends Enum<?>> NMS_POSE_CLASS =
            (Class<? extends Enum<?>>) MinecraftReflection.getMinecraftClass("EntityPose");

    private PoseForcer() {}
    public enum ForcedPose {
        /**
         * Pose "nadando": deixa o modelo na horizontal, rastejando.
         * É o jeito mais próximo de "deitado literalmente no chão" sem
         * precisar de uma cama de verdade por perto. Funciona bem em
         * players; em mobs genéricos (sem animação de nado própria) o
         * modelo pode não reagir da mesma forma.
         */
        LYING_DOWN("SWIMMING"),

        /**
         * Não existe pose de "ajoelhado" no vanilla. Agachado (sneaking)
         * é a aproximação mais próxima visualmente disponível.
         */
        KNEELING("SNEAKING"),

        /**
         * Restaura o estado normal.
         */
        STANDING("STANDING");

        private final String nmsConstantName;

        ForcedPose(String nmsConstantName) {
            this.nmsConstantName = nmsConstantName;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object toNmsPose(ForcedPose pose) {
        Class raw = NMS_POSE_CLASS; // raw type de propósito: evita o problema de wildcard capture do Enum.valueOf
        try {
            return Enum.valueOf(raw, pose.nmsConstantName);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "A constante '" + pose.nmsConstantName + "' não existe na classe EntityPose desta versão do servidor.", e);
        }
    }

    /**
     * Envia o packet de pose forçada para todos os viewers informados.
     * Use {@code STANDING} pra reverter no fim do efeito.
     */
    public static void setPose(LivingEntity target, ForcedPose pose, List<Player> viewers) {
        if (target == null || viewers == null || viewers.isEmpty()) return;

        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        PacketContainer packet = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
        packet.getIntegers().write(0, target.getEntityId());

        WrappedDataWatcher watcher = new WrappedDataWatcher();
        WrappedDataWatcher.Serializer poseSerializer = WrappedDataWatcher.Registry.get(NMS_POSE_CLASS);

        watcher.setObject(
                new WrappedDataWatcher.WrappedDataWatcherObject(POSE_METADATA_INDEX, poseSerializer),
                toNmsPose(pose)
        );

        packet.getWatchableCollectionModifier().write(0, watcher.getWatchableObjects());

        for (Player viewer : viewers) {
            if (!viewer.isOnline()) continue;
            try {
                pm.sendServerPacket(viewer, packet);
            } catch (Exception ignored) {}
        }
    }

    /** Atalho: aplica a pose pra todos os players online que enxergam o alvo. */
    public static void setPoseForAll(LivingEntity target, ForcedPose pose) {
        setPose(target, pose, new java.util.ArrayList<>(target.getWorld().getPlayers()));
    }
}
