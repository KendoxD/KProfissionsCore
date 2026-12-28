package kendo.me.kproffesionscore.entities.events.haki;

import kendo.me.kproffesionscore.utils.skript.SkriptUtils;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Poder de Haki do jogador — equivalente ao "Doriki" de referência (ex.: Mine
 * Mine no Mi): um número único que resume a força geral de um jogador pra
 * qualquer mecânica de Haki (clash entre dois usuários, resistência
 * escalável a knockdown, tiers visuais, etc).
 *
 * Deriva dos 4 status já existentes no Skript (via SkriptUtils), cada um já
 * considerando modos/formas ativas — então um jogador que troca de forma pra
 * uma que buffa INT, por exemplo, automaticamente fica "mais forte em Haki"
 * sem precisar de nenhuma variável nova.
 *
 * Esta classe só CALCULA o valor; ela não aplica nenhum efeito. As mecânicas
 * de clash e knockdown escalável (próximas etapas) vão consumir
 * {@link #getHakiPower(Player)} e {@link #relativeDifference(double, double)}.
 */
public final class HakiPower {

    // Pesos de cada atributo no cálculo do Poder de Haki. Ajuste livremente
    // pra rebalancear sem mexer em mais nada.
    // INT pesa mais: na lore, Haoshoku Haki é sobre força de vontade/espírito,
    // não força física. VIT pesa um pouco mais que STR/DEX por representar
    // resiliência geral.
    private static final double WEIGHT_STR = 1.0;
    private static final double WEIGHT_VIT = 1.2;
    private static final double WEIGHT_INT = 1.5;
    private static final double WEIGHT_DEX = 1.0;

    // Faixas de Poder de Haki que definem o "tier" de um jogador. Só
    // informativo/visual por enquanto (fase futura de tiers visuais) — as
    // mecânicas de clash e knockdown vão comparar o valor BRUTO de
    // getHakiPower, não o tier. Chute inicial: calibrar depois de ver os
    // valores reais de status no fim de jogo.
    private static final double TIER_VETERANO_MIN = 150.0;
    private static final double TIER_COMANDANTE_MIN = 400.0;
    private static final double TIER_YONKOU_MIN = 800.0;

    private HakiPower() {}

    public enum Tier {
        NOVATO, VETERANO, COMANDANTE, YONKOU
    }

    /**
     * Poder de Haki (Doriki) do jogador, calculado a partir dos status finais
     * atuais. Não é cacheado de propósito: se algum modo/forma mudar um
     * status no meio do combate, o valor já reflete isso na próxima chamada.
     */
    public static double getHakiPower(@NotNull Player player) {
        double str = SkriptUtils.getFinalStrength(player);
        double vit = SkriptUtils.getFinalVitality(player);
        double intel = SkriptUtils.getFinalIntelligence(player);
        double dex = SkriptUtils.getFinalDexterity(player);

        return str * WEIGHT_STR
                + vit * WEIGHT_VIT
                + intel * WEIGHT_INT
                + dex * WEIGHT_DEX;
    }

    /** Classifica o Poder de Haki atual do jogador numa faixa. */
    public static Tier getHakiTier(@NotNull Player player) {
        return getHakiTier(getHakiPower(player));
    }

    public static Tier getHakiTier(double hakiPower) {
        if (hakiPower >= TIER_YONKOU_MIN) return Tier.YONKOU;
        if (hakiPower >= TIER_COMANDANTE_MIN) return Tier.COMANDANTE;
        if (hakiPower >= TIER_VETERANO_MIN) return Tier.VETERANO;
        return Tier.NOVATO;
    }

    /**
     * Diferença relativa entre dois poderes de Haki, normalizada entre -1.0
     * e 1.0:
     *   0.0        -> poderes iguais (nenhum dos dois "vence")
     *   próximo de 1.0  -> 'a' é MUITO mais forte que 'b'
     *   próximo de -1.0 -> 'a' é MUITO mais fraco que 'b'
     *
     * Pensada pra alimentar diretamente o clash (fase 2) e o knockdown
     * escalável (fase 3): você passa caster/alvo, pega esse número, e decide
     * o resultado a partir de faixas de threshold (ex.: |diff| < 0.15 =
     * "empate", diff > 0.6 = "knockout completo", etc.) — sem precisar
     * duplicar essa conta em cada mecânica.
     */
    public static double relativeDifference(double powerA, double powerB) {
        double max = Math.max(Math.abs(powerA), Math.abs(powerB));
        if (max <= 0.0) return 0.0;
        return (powerA - powerB) / max;
    }
}