package kendo.me.kproffesionscore.entities.events.haki.rei;


import kendo.me.kproffesionscore.utils.skript.SkriptUtils;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Fadiga do Conqueror's Haki: junta três mecânicas relacionadas, mas
 * distintas, em cima das variáveis do Skript (mesmo padrão do SkriptUtils —
 * nada de estado em memória, então sobrevive a reload/restart):
 * <p>
 * <b>Gauge (recurso):</b> cada cast custa um pedaço de um "tanque" que
 * regenera sozinho com o tempo. O TAMANHO do tanque e a VELOCIDADE de
 * regeneração são calculados a partir dos status do jogador (Vitalidade e
 * Inteligência, respectivamente) — não são mais números fixos iguais pra
 * todo mundo.
 * <p>
 * <b>Cooldown fixo:</b> um tempo mínimo (em segundos) que precisa passar
 * entre dois casts, não importa quanto gauge o jogador tenha sobrando.
 * Diferente do gauge, esse valor é global e configurável numa única
 * constante em segundos — não escala com status.
 * <p>
 * <b>Overuse (fadiga por spam):</b> mesmo com gauge e cooldown liberados,
 * usar muitas vezes seguidas empilha um debuff que reduz a potência do
 * próximo golpe. Os stacks decaem sozinhos com o tempo. (Esses valores
 * continuam globais por enquanto — dá pra escalá-los por status também,
 * do mesmo jeito que o gauge, se fizer sentido mais pra frente.)
 * <p>
 * Todos usam "regen/decay preguiçoso": guardamos o último valor + o
 * timestamp da última atualização, e recalculamos o valor atual só quando
 * alguém pergunta — matematicamente idêntico a atualizar tick a tick, sem o
 * custo de rodar isso constantemente pra todo jogador online.
 */
public final class HakiFatigue {

    // --- Gauge (recurso gasto por cast) — escala com status do jogador ---

    // Tamanho do tanque: base + bônus por Vitalidade (reserva de energia/resistência).
    private static final double GAUGE_MAX_BASE = 50.0;
    private static final double GAUGE_MAX_PER_VIT = 2.0;

    // Regeneração por segundo: base + bônus por Inteligência (recuperação
    // mental/espiritual — coerente com o peso que INT já tem no Poder de
    // Haki, por representar força de vontade).
    private static final double GAUGE_REGEN_BASE = 1.0;
    private static final double GAUGE_REGEN_PER_INT = 0.05;

    // Custo por cast: fixo de PROPÓSITO (não escala com status). Como o
    // tanque (GAUGE_MAX) já cresce com VIT, um jogador com mais Vitalidade
    // naturalmente consegue mais casts antes de esvaziar, sem precisar
    // mexer no custo também. Se quiser que o custo escale (ex.: como % do
    // tanque em vez de valor fixo), é só trocar esta constante por uma
    // fórmula em getGaugeMax(player) * ALGUMA_FRACAO.
    private static final double GAUGE_COST_PER_CAST = 40.0;

    // --- Cooldown fixo entre usos (independente do gauge) ---
    // Tempo mínimo, EM SEGUNDOS, entre dois casts — não importa quanto
    // gauge sobrou. Ajuste só esse número pra mudar o cooldown de todo
    // mundo; não precisa mexer em mais nada.
    private static final long HAKI_COOLDOWN_SECONDS = 5L;

    // --- Overuse (fadiga por uso repetido em pouco tempo) — global por enquanto ---
    // Cada cast soma +1 stack; stacks decaem sozinhos com o tempo se não usar de novo.
    private static final double OVERUSE_MAX_STACKS = 5.0;
    private static final double OVERUSE_DECAY_PER_SECOND = 0.15; // ~6.6s pra decair 1 stack inteiro
    // A partir do 2º stack (o 1º cast não é penalizado), cada stack extra tira esse % de potência.
    private static final double OVERUSE_PENALTY_PER_STACK = 0.15;
    // Piso de potência: nunca fica mais fraco que isso, por mais que empilhe overuse.
    private static final double OVERUSE_MIN_MULTIPLIER = 0.4;

    private HakiFatigue() {}

    /**
     * Resultado de uma tentativa de cast: ou foi permitido (com a potência
     * calculada), ou foi bloqueado — e se foi por cooldown, já vem com
     * quanto tempo falta, pronto pra mostrar numa mensagem.
     */
    public static final class CastAttempt {
        public final boolean allowed;
        /** Válido só quando {@code allowed} é true. */
        public final double potency;
        /** Se true, o bloqueio foi por cooldown; se false (e allowed=false), foi por falta de gauge. */
        public final boolean blockedByCooldown;
        /** Válido só quando {@code blockedByCooldown} é true. */
        public final double remainingCooldownSeconds;

        private CastAttempt(boolean allowed, double potency, boolean blockedByCooldown, double remainingCooldownSeconds) {
            this.allowed = allowed;
            this.potency = potency;
            this.blockedByCooldown = blockedByCooldown;
            this.remainingCooldownSeconds = remainingCooldownSeconds;
        }
    }

    // ------------------------------------------------------------------
    // Consulta (não consome nada — seguro pra checar antes de decidir algo,
    // ex.: mostrar uma barra de gauge na UI, ou avisar "ainda em cooldown"
    // antes de deixar o jogador nem tentar usar a habilidade)
    // ------------------------------------------------------------------

    /** Tamanho do tanque de gauge do jogador, calculado a partir da Vitalidade final. */
    public static double getGaugeMax(@NotNull Player player) {
        double vit = SkriptUtils.getFinalVitality(player);
        return GAUGE_MAX_BASE + vit * GAUGE_MAX_PER_VIT;
    }

    /** Regeneração de gauge por segundo do jogador, calculada a partir da Inteligência final. */
    public static double getGaugeRegenPerSecond(@NotNull Player player) {
        double intel = SkriptUtils.getFinalIntelligence(player);
        return GAUGE_REGEN_BASE + intel * GAUGE_REGEN_PER_INT;
    }

    /** Gauge atual do jogador, já considerando a regeneração desde a última atualização. */
    public static double getGauge(@NotNull Player player) {
        return computeCurrentGauge(player);
    }

    public static boolean hasEnoughGauge(@NotNull Player player) {
        return computeCurrentGauge(player) >= GAUGE_COST_PER_CAST;
    }

    /** Segundos restantes de cooldown (0 se já pode usar de novo). */
    public static double getRemainingCooldownSeconds(@NotNull Player player) {
        double lastCastMillis = SkriptUtils.getSkriptVariable(player, "haki.lastCastAt");
        if (lastCastMillis <= 0.0) {
            return 0.0;
        }

        double elapsedSeconds = (System.currentTimeMillis() - lastCastMillis) / 1000.0;
        return Math.max(0.0, HAKI_COOLDOWN_SECONDS - elapsedSeconds);
    }

    public static boolean isOnCooldown(@NotNull Player player) {
        return getRemainingCooldownSeconds(player) > 0.0;
    }

    /** O cooldown fixo configurado atualmente, em segundos (igual pra todo mundo). */
    public static long getCooldownSeconds() {
        return HAKI_COOLDOWN_SECONDS;
    }

    /** Stacks de overuse atuais, já considerando o decaimento desde a última atualização. */
    public static double getOveruseStacks(@NotNull Player player) {
        return computeCurrentOveruseStacks(player);
    }

    /**
     * Multiplicador de potência atual (entre OVERUSE_MIN_MULTIPLIER e 1.0)
     * SEM registrar um novo cast — útil só pra exibir/debugar. Pra
     * efetivamente gastar gauge, respeitar cooldown e avançar o overuse de
     * um cast de verdade, use {@link #registerCast(Player)}.
     */
    public static double getOveruseMultiplier(@NotNull Player player) {
        return potencyFromStacks(computeCurrentOveruseStacks(player));
    }

    // ------------------------------------------------------------------
    // Ação: registrar um cast de verdade
    // ------------------------------------------------------------------

    /**
     * Tenta registrar um novo cast de Conqueror's Haki: checa cooldown,
     * depois checa e consome gauge, e avança o contador de overuse.
     *
     * @return um {@link CastAttempt} com {@code allowed=true} e a potência
     *         calculada, ou {@code allowed=false} indicando o motivo do
     *         bloqueio (cooldown ou gauge). Nada é consumido se bloqueado.
     */
    public static CastAttempt registerCast(@NotNull Player player) {
        double remainingCooldown = getRemainingCooldownSeconds(player);
        if (remainingCooldown > 0.0) {
            return new CastAttempt(false, 0.0, true, remainingCooldown);
        }

        double gauge = computeCurrentGauge(player);
        if (gauge < GAUGE_COST_PER_CAST) {
            return new CastAttempt(false, 0.0, false, 0.0);
        }

        saveGauge(player, gauge - GAUGE_COST_PER_CAST);

        double stacks = Math.min(OVERUSE_MAX_STACKS, computeCurrentOveruseStacks(player) + 1.0);
        saveOveruseStacks(player, stacks);

        SkriptUtils.setVariable(player, "haki.lastCastAt", (double) System.currentTimeMillis());

        return new CastAttempt(true, potencyFromStacks(stacks), false, 0.0);
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private static double computeCurrentGauge(Player player) {
        double stored = SkriptUtils.getSkriptVariable(player, "haki.gauge");
        double lastUpdateMillis = SkriptUtils.getSkriptVariable(player, "haki.gaugeUpdate");
        double max = getGaugeMax(player);

        // Nunca setado ainda = primeira vez que o jogador mexe com Haki: tanque cheio.
        if (lastUpdateMillis <= 0.0) {
            return max;
        }

        double elapsedSeconds = (System.currentTimeMillis() - lastUpdateMillis) / 1000.0;
        return Math.min(max, stored + elapsedSeconds * getGaugeRegenPerSecond(player));
    }

    private static void saveGauge(Player player, double gauge) {
        SkriptUtils.setVariable(player, "haki.gauge", gauge);
        SkriptUtils.setVariable(player, "haki.gaugeUpdate", (double) System.currentTimeMillis());
    }

    private static double computeCurrentOveruseStacks(Player player) {
        double stored = SkriptUtils.getSkriptVariable(player, "haki.overuseStacks");
        double lastUpdateMillis = SkriptUtils.getSkriptVariable(player, "haki.overuseUpdate");

        if (lastUpdateMillis <= 0.0) {
            return 0.0;
        }

        double elapsedSeconds = (System.currentTimeMillis() - lastUpdateMillis) / 1000.0;
        return Math.max(0.0, stored - elapsedSeconds * OVERUSE_DECAY_PER_SECOND);
    }

    private static void saveOveruseStacks(Player player, double stacks) {
        SkriptUtils.setVariable(player, "haki.overuseStacks", stacks);
        SkriptUtils.setVariable(player, "haki.overuseUpdate", (double) System.currentTimeMillis());
    }

    /** 1 stack = potência cheia (o cast que acabou de acontecer não se penaliza). */
    private static double potencyFromStacks(double stacks) {
        double multiplier = 1.0 - Math.max(0.0, stacks - 1.0) * OVERUSE_PENALTY_PER_STACK;
        return Math.max(OVERUSE_MIN_MULTIPLIER, multiplier);
    }
}