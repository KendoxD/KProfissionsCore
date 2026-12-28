package kendo.me.kproffesionscore.entities.events.haki.rei;
import kendo.me.kproffesionscore.KProfessionsCore;
import kendo.me.kproffesionscore.builder.MovementFreezeManager;
import kendo.me.kproffesionscore.builder.entities.CustomEntity;
import kendo.me.kproffesionscore.builder.entities.EntityBuilder;
import kendo.me.kproffesionscore.builder.entities.PoseForcer;
import kendo.me.kproffesionscore.entities.events.haki.HakiPower;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
TODO: adicionar haki nas maos
 - adicionar area do haki escalavel


 */
/**
 * Efeito visual estilo "Haki do Rei". A ideia de leitura é sempre em 3 tempos,
 * um depois do outro (nunca tudo em cima ao mesmo tempo):
 *
 *   0) Antes de qualquer coisa, {@link HakiFatigue} verifica cooldown e
 *      consome gauge do caster. Bloqueado por qualquer um dos dois, o cast
 *      é cancelado ali mesmo com uma mensagem no chat (ver retorno de
 *      {@link #cast}). Se passou, o overuse (uso repetido em pouco tempo)
 *      escala pra baixo o alcance, a quantidade de raios e o Poder de Haki
 *      efetivo desse cast em específico.
 *   1) Explosão estoura no peito do player, virada pra frente.
 *   2) Os raios do corpo nascem "radiando" a partir do ponto de impacto —
 *      primeiro os mais perto da altura do peito, depois abrindo simétrico
 *      (esquerda+direita sempre juntos) pra cima e pra baixo.
 *   3) Só então o anel da borda aparece, começando de frente pro caster e se
 *      abrindo pros dois lados, marcando a área de atuação.
 *   4) Por fim o knockdown: cada alvo dentro do raio de ação tem seu Poder
 *      de Haki (ver {@link HakiPower}) comparado com o do caster. Se o alvo
 *      for um jogador muito mais forte, ele simplesmente não é afetado; se
 *      os poderes forem parecidos, vira uma DISPUTA DE VERDADE — os dois
 *      travados no lugar, raios convergindo pro meio, e um estouro grande no
 *      final que empurra os dois pra trás (ver {@link #applyClashTie}); caso
 *      contrário o alvo fica deitado por um tempo escalado pela diferença de
 *      poder (até o máximo, se a diferença for grande). Mobs comuns (sem
 *      status no Skript) continuam sempre levando o knockout completo, como
 *      antes. Se vários alvos caem juntos, cada um tem uma pitada de atraso
 *      na PARTE VISUAL do impacto pra não piscar tudo de uma vez.
 */
public class ConqueorsHaki {
    private static final Random RANDOM = new Random();

    // --- Ajuste conforme seu resource pack ---
    private static final Material BOLT_MATERIAL = Material.COAL;
    private static final Material EXPLOSION_MATERIAL = Material.COAL;

    // Quantidade de frames de cada flipbook
    private static final int RAIO1_FRAMES = 16;
    private static final int RAIO2_FRAMES = 16;
    private static final int EXPLOSION_FRAMES = 16;

    // Custom Model Data inicial de cada flipbook no seu resource pack.
    private static final int RAIO1_BASE_CMD = 66;
    private static final int RAIO2_BASE_CMD = 82;
    private static final int EXPLOSION_BASE_CMD = 49;

    private static final long BASE_TICKS_PER_FRAME = 2L; // velocidade "de base" da animação de cada raio/explosão

    // Explosão dispara imediata; os raios só começam a nascer esse tanto
    // de ticks depois, pra explosão sempre vir "primeiro" visualmente.
    private static final long BOLT_START_DELAY_AFTER_EXPLOSION = 4L;

    // Cascata: cada "par" (esquerda+direita na mesma altura) do burst
    // principal nasce X ticks depois do par anterior.
    private static final long BOLT_STAGGER_TICKS = 2L;

    // Distância horizontal mínima/máxima do EIXO do corpo do player pros raios
    // do burst principal. Isso é medido perpendicular ao corpo (não é afetado
    // pela altura), então BOLT_MIN_DIST > raio da hitbox do player (~0.3)
    // garante que o raio nunca nasce dentro do modelo.
    private static final double BOLT_MIN_DIST = 0.6;
    private static final double BOLT_MAX_DIST = 1.6;

    // Faixa de altura (em blocos, relativa ao "center" passado) que os raios
    // cobrem ao longo do corpo: do pé até acima da cabeça.
    private static final double BOLT_MIN_HEIGHT = -0.9;
    private static final double BOLT_MAX_HEIGHT = 1.3;

    // Anel na borda da área de atuação
    private static final int RING_BOLT_COUNT = 12;
    private static final long RING_STAGGER_TICKS = 1L; // dá o efeito de "onda" se espalhando ao redor

    // Pequena pausa entre o burst do corpo terminar e o anel começar a
    // aparecer, pra ler como uma sequência em vez de tudo junto.
    private static final long RING_DELAY_AFTER_BODY_BURST_TICKS = 3L;
    // Pequena pausa entre o anel terminar e o knockdown (queda) acontecer.
    private static final long KNOCKDOWN_DELAY_AFTER_RING_TICKS = 4L;

    // Rajada de impacto em cada alvo derrubado
    private static final int TARGET_BOLT_COUNT = 4;
    private static final long TARGET_STAGGER_TICKS = 1L;
    private static final double TARGET_BOLT_MIN_DIST = 0.35;
    private static final double TARGET_BOLT_MAX_DIST = 0.9;
    private static final double TARGET_MIN_HEIGHT = -0.3;
    private static final double TARGET_MAX_HEIGHT = 0.3;
    // Se vários alvos caem no mesmo golpe, cada um recebe esse tanto de
    // atraso extra em relação ao anterior só na PARTE VISUAL do impacto (a
    // queda/imobilização em si continua instantânea), pra não piscar tudo
    // ao mesmo tempo na tela quando pega um grupo.
    private static final long TARGET_STAGGER_BETWEEN_ENTITIES_TICKS = 2L;

    // Altura do peito em relação ao pé do player (Y local), pra centralizar a explosão ali
    private static final double CHEST_HEIGHT_OFFSET = -0.6;

    private static final long KNOCKDOWN_DURATION_TICKS = 60L; // 3s a 20tps

    // --- Clash de Haki (ver HakiPower.relativeDifference) ---
    // diff = relativeDifference(casterPower, targetPower), de -1.0 a 1.0:
    //   diff < -CLASH_TIE_THRESHOLD                          -> alvo mais forte: imune, não sofre nada
    //   |diff| <= CLASH_TIE_THRESHOLD                         -> empate: disputa grande (ver applyClashTie)
    //   CLASH_TIE_THRESHOLD < diff < CLASH_FULL_KO_THRESHOLD  -> knockdown parcial, escalado entre os dois
    //   diff >= CLASH_FULL_KO_THRESHOLD                        -> knockout completo (duração cheia)
    private static final double CLASH_TIE_THRESHOLD = 0.15;
    private static final double CLASH_FULL_KO_THRESHOLD = 0.6;

    // Duração mínima de um knockdown parcial (na borda do empate), escalando
    // linearmente até KNOCKDOWN_DURATION_TICKS na borda do knockout completo.
    private static final long PARTIAL_KNOCKDOWN_MIN_TICKS = 15L; // ~0.75s a 20tps

    // --- Clash "grande" quando os poderes empatam (ver applyClashTie) ---
    // Duração da disputa antes do estouro final. O freeze dos dois
    // participantes dura EXATAMENTE esse tempo, terminando bem na hora do
    // clímax — se congelasse depois do empurrão final, o freeze cancelaria
    // o próprio empurrão.
    private static final long CLASH_BUILDUP_TICKS = 24L; // ~1.2s a 20tps
    // A cada quantos ticks nasce um novo par de raios convergindo pro centro.
    private static final long CLASH_PULSE_INTERVAL_TICKS = 4L;
    // Altura (a partir dos pés) do ponto de encontro dos dois haki.
    private static final double CLASH_MIDPOINT_HEIGHT_OFFSET = 1.0;
    // Onda de choque final: quantidade de raios no anel e o raio dela.
    private static final int CLASH_SHOCKWAVE_BOLT_COUNT = 16;
    private static final long CLASH_SHOCKWAVE_STAGGER_TICKS = 1L;
    private static final double CLASH_SHOCKWAVE_RADIUS = 3.0;
    // Empurrão final, bem mais forte que um choque comum.
    private static final double CLASH_FINAL_KNOCKBACK_STRENGTH = 1.4;

    // Registro de quem está NO MEIO de uma disputa agora, pra evitar que a
    // cena dispare duas vezes quando os dois lados usam o Haki quase ao
    // mesmo tempo (cada cast processa o outro como alvo de forma
    // independente). Estado transitório de verdade (dura só a duração da
    // disputa), por isso fica em memória em vez de variável do Skript.
    private static final Set<UUID> playersInActiveClash = ConcurrentHashMap.newKeySet();

    private final MovementFreezeManager freezeManager;

    public ConqueorsHaki(MovementFreezeManager freezeManager) {
        this.freezeManager = freezeManager;
    }

    /**
     * Dispara o efeito.
     *
     * @param caster        quem está usando o Haki
     * @param radius        raio de ação (depende da força do player, você
     *                      calcula isso antes e passa aqui) — antes de ser
     *                      usado, é escalado pela potência atual (ver
     *                      {@link HakiFatigue})
     * @param boltCount     quantos "raios" saem do corpo do caster — também
     *                      escalado pela potência atual
     * @param useSecondBolt se true, alterna entre raio1 e raio2 pra variar
     *                      visualmente
     * @return false se o cast foi bloqueado por cooldown ou falta de gauge
     *         (nada é consumido nesse caso; o jogador recebe uma mensagem no
     *         chat explicando o motivo); true se o efeito foi disparado.
     */
    public boolean cast(Player caster, double radius, int boltCount, boolean useSecondBolt) {
        // Checa cooldown, checa e consome gauge, e avança o overuse. Se
        // bloqueado por qualquer um dos dois, cancela tudo antes de gastar
        // qualquer processamento — e avisa o jogador no chat o motivo.
        HakiFatigue.CastAttempt attempt = HakiFatigue.registerCast(caster);
        if (!attempt.allowed) {
            if (attempt.blockedByCooldown) {
                long secondsLeft = (long) Math.ceil(attempt.remainingCooldownSeconds);
                caster.sendMessage(ChatColor.RED + "Aguarde mais " + secondsLeft
                        + "s para usar o Haki do Rei novamente.");
            } else {
                caster.sendMessage(ChatColor.RED + "Você está sem energia de Haki suficiente pra usar isso agora.");
            }
            return false;
        }
        double potency = attempt.potency;

        // Overuse (usou muitas vezes seguidas em pouco tempo) reduz o
        // alcance e a quantidade de raios do golpe atual — e, lá na frente,
        // também reduz o Poder de Haki efetivo usado no clash.
        double scaledRadius = radius * potency;
        int scaledBoltCount = Math.max(1, (int) Math.round(boltCount * potency));

        Location origin = caster.getLocation();
        List<Player> viewers = new ArrayList<>(origin.getWorld().getPlayers());

        Location bodyCenter = origin.clone().add(0, CHEST_HEIGHT_OFFSET * 0.6, 0);
        float casterYaw = origin.getYaw();

        // Duração de cada etapa, calculada a partir da contagem real de
        // raios, pra a próxima etapa só começar quando a anterior já tiver
        // terminado de aparecer (em vez de datas fixas "no chute").
        int pairTotal = Math.max(1, (scaledBoltCount + 1) / 2);
        long bodyBurstDuration = (pairTotal - 1) * BOLT_STAGGER_TICKS;
        long ringStartDelay = BOLT_START_DELAY_AFTER_EXPLOSION + bodyBurstDuration + RING_DELAY_AFTER_BODY_BURST_TICKS;
        long ringDuration = (RING_BOLT_COUNT - 1) * RING_STAGGER_TICKS;
        long knockdownDelay = ringStartDelay + ringDuration + KNOCKDOWN_DELAY_AFTER_RING_TICKS;

        // 1) Explosão primeiro, imediata
        spawnExplosion(origin, viewers);

        // 2) Corpo: raios "radiam" a partir do ponto de impacto (peito),
        //    abrindo simétrico pra cima e pra baixo — não em ordem arbitrária.
        Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                () -> spawnBoltsAround(bodyCenter, viewers, scaledBoltCount, BOLT_MIN_DIST, BOLT_MAX_DIST,
                        BOLT_MIN_HEIGHT, BOLT_MAX_HEIGHT, useSecondBolt, BOLT_STAGGER_TICKS, casterYaw),
                BOLT_START_DELAY_AFTER_EXPLOSION);

        // 3) Só depois do burst do corpo terminar é que o anel da borda entra,
        //    começando de frente pro caster e se abrindo pros dois lados.
        Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                () -> spawnAreaRing(origin, scaledRadius, viewers, casterYaw),
                ringStartDelay);

        // 4) Knockdown só depois do anel terminar de se desenhar
        Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                () -> applyKnockdown(caster, origin, scaledRadius, viewers, potency), knockdownDelay);

        return true;
    }

    // ------------------------------------------------------------------
    // Raios saindo de cada lado de um ponto de referência (usado tanto no
    // corpo do player quanto, depois, como rajada de impacto, nos alvos
    // atingidos)
    // ------------------------------------------------------------------
    private void spawnBoltsAround(Location center, List<Player> viewers, int boltCount,
                                  double minDist, double maxDist, double minHeight, double maxHeight,
                                  boolean useSecondBolt, long staggerTicks, float referenceYawDeg) {
        int pairTotal = Math.max(1, (boltCount + 1) / 2);
        int[] rankByPair = radiateFromCenterOrder(pairTotal);

        for (int i = 0; i < boltCount; i++) {
            int index = i;
            int pairIndex = i / 2;
            long delay = rankByPair[pairIndex] * staggerTicks;
            Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                    () -> spawnSideDiagonalBolt(center, viewers, index, boltCount, minDist, maxDist,
                            minHeight, maxHeight, useSecondBolt, referenceYawDeg),
                    delay);
        }
    }

    /**
     * Pra cada "par" de altura (esquerda+direita), define em que ordem
     * temporal ele nasce: o par mais perto do centro (altura do peito, onde
     * a explosão bateu) nasce primeiro, e a onda se abre simetricamente pra
     * cima e pra baixo a partir dali. O resultado lê como energia se
     * espalhando a partir do impacto, em vez de raios aparecendo em ordem
     * de índice arbitrária — que era o que dava a sensação de "spam".
     * A ALTURA de cada par continua exatamente a mesma de antes; isso só
     * muda a ORDEM no tempo em que cada altura aparece.
     */
    private int[] radiateFromCenterOrder(int pairTotal) {
        Integer[] order = new Integer[pairTotal];
        for (int i = 0; i < pairTotal; i++) order[i] = i;

        double center = (pairTotal - 1) / 2.0;
        Arrays.sort(order, (a, b) -> Double.compare(Math.abs(a - center), Math.abs(b - center)));

        int[] rank = new int[pairTotal];
        for (int r = 0; r < pairTotal; r++) rank[order[r]] = r;
        return rank;
    }

    /**
     * Um raio saindo lateralmente (esquerda ou direita, alternando), a uma
     * distância horizontal FIXA e garantida do eixo do corpo (nunca menor
     * que {@code minDist}), variando apenas a altura ao longo do corpo — do
     * pé até acima da cabeça. Como a distância horizontal não depende do
     * ângulo vertical, o raio nunca nasce dentro/atravessando o player.
     */
    private void spawnSideDiagonalBolt(Location center, List<Player> viewers, int index, int total,
                                       double minDist, double maxDist, double minHeight, double maxHeight,
                                       boolean useSecondBolt, float referenceYawDeg) {
        double referenceYawRad = Math.toRadians(referenceYawDeg);
        double rightYawRad = referenceYawRad + Math.PI / 2.0;
        double rightX = -Math.sin(rightYawRad);
        double rightZ = Math.cos(rightYawRad);

        int side = (index % 2 == 0) ? 1 : -1; // alterna esquerda/direita
        int pairIndex = index / 2;
        int pairTotal = Math.max(1, (total + 1) / 2);

        // Distância horizontal do eixo do corpo — SEMPRE dentro de [minDist, maxDist],
        // independente da altura. É isso que garante que o raio nunca nasce
        // dentro do modelo do player.
        double horizontalDist = minDist + RANDOM.nextDouble() * (maxDist - minDist);

        // Altura ao longo do corpo (pé -> acima da cabeça), independente da distância horizontal
        double heightFraction = (pairTotal <= 1) ? 0.5 : (double) pairIndex / (pairTotal - 1);
        double heightOffset = minHeight + heightFraction * (maxHeight - minHeight);

        double dirX = rightX * side;
        double dirZ = rightZ * side;

        Location boltLoc = center.clone().add(dirX * horizontalDist, heightOffset, dirZ * horizontalDist);

        // yaw/pitch aqui só orientam o sprite, não mexem mais na posição de spawn.
        // IMPORTANTE: o "vetor de frente" do Minecraft é (-sin(yaw), cos(yaw)) — repara
        // no sinal negativo no X (é a mesma fórmula usada acima pra rightX/rightZ).
        // Pra voltar de um vetor direção pro yaw correto, tem que negar o dirX aqui,
        // senão o resultado sai espelhado (raio virado pra dentro em vez de pra fora).
        double yawDeg = Math.toDegrees(Math.atan2(-dirX, dirZ));
        double pitchDeg = Math.toDegrees(Math.atan2(heightOffset, horizontalDist));

        boltLoc.setYaw((float) yawDeg);
        boltLoc.setPitch((float) -pitchDeg); // pitch do Minecraft é invertido (negativo = pra cima)

        // pairIndex como "seed" da variante: os dois lados do mesmo par usam
        // a mesma textura (fica simétrico), e pares consecutivos alternam
        // entre raio1/raio2 — dá ritmo visual em vez de sorteio aleatório.
        spawnAndAnimateBolt(boltLoc, viewers, useSecondBolt, (float) yawDeg, (float) pitchDeg, pairIndex);
    }

    private void spawnAndAnimateBolt(Location boltLoc, List<Player> viewers, boolean useSecondBolt,
                                     float yawDeg, float pitchDeg, int variantSeed) {
        // Alterna raio1/raio2 de forma determinística (em vez de sortear a cada
        // chamada), pra dar um ritmo visual reconhecível em vez de agrupamentos
        // aleatórios do mesmo frame lado a lado.
        boolean secondVariant = useSecondBolt && (variantSeed % 2 != 0);
        int frameCount = secondVariant ? RAIO2_FRAMES : RAIO1_FRAMES;
        int baseCmd = secondVariant ? RAIO2_BASE_CMD : RAIO1_BASE_CMD;

        EntityBuilder builder = new EntityBuilder(nextEntityId())
                .setLocation(boltLoc)
                .setModel(frameItem(BOLT_MATERIAL, baseCmd))
                .setInvisible(true)
                .setSmall(true)
                .setMarker(true)
                .setNoBasePlate(true)
                // Se o sprite ficar de cabeça pra baixo ou inclinado ao contrário
                // no seu resource pack, troca "-pitchDeg" por "pitchDeg" aqui.
                .setHeadPose(-pitchDeg, yawDeg, 0f);

        CustomEntity bolt = builder.build();
        bolt.spawn(viewers);

        animateFrames(bolt, BOLT_MATERIAL, baseCmd, frameCount, bolt::remove);
    }

    // ------------------------------------------------------------------
    // Anel na borda da área de atuação (dá noção visual do alcance)
    // ------------------------------------------------------------------
    private void spawnAreaRing(Location origin, double radius, List<Player> viewers, float casterYawDeg) {
        // Ordena os pontos do anel pela proximidade angular com a direção que
        // o caster tava olhando: o anel abre feito um leque a partir da frente
        // dele, em vez de "girar" a partir de um ponto arbitrário do mundo.
        Integer[] order = new Integer[RING_BOLT_COUNT];
        for (int i = 0; i < RING_BOLT_COUNT; i++) order[i] = i;

        Arrays.sort(order, (a, b) -> {
            double angleA = (360.0 / RING_BOLT_COUNT) * a;
            double angleB = (360.0 / RING_BOLT_COUNT) * b;
            return Double.compare(angularDistance(angleA, casterYawDeg), angularDistance(angleB, casterYawDeg));
        });

        for (int rank = 0; rank < RING_BOLT_COUNT; rank++) {
            int i = order[rank];
            double angleDeg = (360.0 / RING_BOLT_COUNT) * i;
            double rad = Math.toRadians(angleDeg);
            double x = Math.sin(rad) * radius;
            double z = Math.cos(rad) * radius;

            Location edgeLoc = origin.clone().add(x, 0.1, z);

            long delay = rank * RING_STAGGER_TICKS;
            // Mesmo espelhamento do burst principal: precisa negar o ângulo pra
            // virar o raio pra fora do centro em vez de pra dentro.
            Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                    () -> spawnAndAnimateBolt(edgeLoc, viewers, true, (float) -angleDeg, 0f, i),
                    delay);
        }
    }

    /** Menor diferença angular entre dois ângulos (0 a 180°), sem se importar com o sentido. */
    private double angularDistance(double angleDegA, double angleDegB) {
        double diff = Math.abs(angleDegA - angleDegB) % 360.0;
        return diff > 180.0 ? 360.0 - diff : diff;
    }

    // ------------------------------------------------------------------
    // Explosão central (peito do player), sempre a primeira coisa a
    // aparecer, virada pra frente (mesma direção que o player olha)
    // ------------------------------------------------------------------
    private void spawnExplosion(Location origin, List<Player> viewers) {
        Location chestLoc = origin.clone().add(0, CHEST_HEIGHT_OFFSET, 0);
        float facingYaw = origin.getYaw(); // direção que o player estava olhando ao usar o Haki
        spawnExplosionAt(chestLoc, viewers, facingYaw);
    }

    /**
     * Núcleo do spawn de explosão, já numa localização EXATA (sem aplicar
     * nenhum offset) — usado tanto pela explosão normal do cast quanto pelo
     * estouro final do clash grande (ver {@link #resolveClashClimax}).
     */
    private void spawnExplosionAt(Location exactLocation, List<Player> viewers, float facingYaw) {
        EntityBuilder builder = new EntityBuilder(nextEntityId())
                .setLocation(exactLocation)
                .setModel(frameItem(EXPLOSION_MATERIAL, EXPLOSION_BASE_CMD))
                .setInvisible(true)
                .setSmall(false)
                .setMarker(true)
                .setNoBasePlate(true)
                .setHeadPose(0f, facingYaw, 0f);

        CustomEntity explosion = builder.build();
        explosion.spawn(viewers);
        explosion.spawnParticle(Particle.EXPLOSION_LARGE, 1, 0);

        animateFrames(explosion, EXPLOSION_MATERIAL, EXPLOSION_BASE_CMD, EXPLOSION_FRAMES, explosion::remove);
    }

    // ------------------------------------------------------------------
    // Animação de frames (flipbook) com timing não-linear pra ficar mais
    // fluido: os frames do começo/fim ficam um pouco mais na tela (fade),
    // o meio passa mais rápido — em vez de trocar tudo em intervalo fixo.
    // ------------------------------------------------------------------
    private void animateFrames(CustomEntity entity, Material material, int baseCmd, int frameCount, Runnable onFinish) {
        scheduleFrame(entity, material, baseCmd, 0, frameCount, onFinish);
    }

    private void scheduleFrame(CustomEntity entity, Material material, int baseCmd, int frame, int frameCount, Runnable onFinish) {
        if (frame >= frameCount) {
            onFinish.run();
            return;
        }
        entity.updateModel(frameItem(material, baseCmd + frame));
        long duration = frameDuration(frame, frameCount);
        Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                () -> scheduleFrame(entity, material, baseCmd, frame + 1, frameCount, onFinish),
                duration);
    }

    /** Frames do início/fim do flipbook ficam mais tempo na tela (fade in/out), meio é mais rápido. */
    private long frameDuration(int frame, int total) {
        int edge = Math.max(1, total / 5);
        if (frame < edge || frame >= total - edge) {
            return BASE_TICKS_PER_FRAME + 2;
        }
        return BASE_TICKS_PER_FRAME;
    }

    private ItemStack frameItem(Material material, int customModelData) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setCustomModelData(customModelData);
            item.setItemMeta(meta);
        }
        return item;
    }

    // ------------------------------------------------------------------
    // Efeito de "deitar/ajoelhar" em área, com clash de Haki: cada alvo tem
    // seu Poder de Haki comparado com o do caster antes de decidir o que
    // acontece com ele (imune / disputa grande / knockdown parcial / knockout total).
    // ------------------------------------------------------------------
    private void applyKnockdown(Player caster, Location origin, double radius, List<Player> viewers, double potency) {
        // Overuse não reduz só o alcance/quantidade de raios — também pesa
        // menos no clash: um golpe "cansado" é literalmente mais fraco.
        double casterPower = HakiPower.getHakiPower(caster) * potency;
        int targetIndex = 0;

        for (LivingEntity target : origin.getWorld().getLivingEntities()) {
            if (target.equals(caster)) continue;
            if (target.getLocation().distanceSquared(origin) > radius * radius) continue;

            ClashOutcome outcome = resolveClash(casterPower, target);
            if (outcome.result == ClashResult.TARGET_IMMUNE) {
                // Alvo com Poder de Haki bem maior: o golpe simplesmente não o afeta.
                continue;
            }

            // A resolução em si acontece na hora, pra não perder responsividade
            // — só o BURST VISUAL de cada alvo recebe um pequeno atraso
            // crescente, pra quando vários alvos são atingidos juntos o
            // impacto não piscar tudo de uma vez na tela.
            long visualOffset = targetIndex * TARGET_STAGGER_BETWEEN_ENTITIES_TICKS;
            targetIndex++;

            if (outcome.result == ClashResult.CLASH_TIE) {
                applyClashTie(caster, origin, target, visualOffset);
                continue;
            }

            // KNOCKOUT_PARTIAL ou KNOCKOUT_FULL: a duração já vem calculada pelo resolveClash.
            long duration = outcome.knockdownDurationTicks;

            // Escolha aqui a pose: LYING_DOWN (deitado) ou KNEELING (ajoelhado)
            PoseForcer.setPose(target, PoseForcer.ForcedPose.LYING_DOWN, viewers);
            freezeManager.freeze(target, duration);

            float targetYaw = target.getLocation().getYaw();
            Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(), () -> {
                if (!target.isValid()) return;
                Location targetChest = target.getLocation().add(0, CHEST_HEIGHT_OFFSET * 0.7, 0);
                spawnBoltsAround(targetChest, viewers, TARGET_BOLT_COUNT,
                        TARGET_BOLT_MIN_DIST, TARGET_BOLT_MAX_DIST, TARGET_MIN_HEIGHT, TARGET_MAX_HEIGHT,
                        true, TARGET_STAGGER_TICKS, targetYaw);
            }, visualOffset);

            // Reverte a pose no fim automaticamente
            Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(), () -> {
                if (target.isValid()) {
                    PoseForcer.setPose(target, PoseForcer.ForcedPose.STANDING, viewers);
                }
            }, duration);
        }
    }

    private enum ClashResult { TARGET_IMMUNE, CLASH_TIE, KNOCKOUT_PARTIAL, KNOCKOUT_FULL }

    private static final class ClashOutcome {
        final ClashResult result;
        final long knockdownDurationTicks;

        ClashOutcome(ClashResult result, long knockdownDurationTicks) {
            this.result = result;
            this.knockdownDurationTicks = knockdownDurationTicks;
        }
    }

    /**
     * Decide o resultado do golpe pra UM alvo específico, comparando o Poder
     * de Haki do caster com o do alvo (ver {@link HakiPower}).
     * <p>
     * Mobs comuns (qualquer {@link LivingEntity} que não seja {@link Player})
     * não têm status no Skript, então contam como Poder de Haki 0 — ou seja,
     * continuam sempre levando o knockout completo, exatamente como era
     * antes dessa mudança.
     */
    private ClashOutcome resolveClash(double casterPower, LivingEntity target) {
        double targetPower = (target instanceof Player) ? HakiPower.getHakiPower((Player) target) : 0.0;
        double diff = HakiPower.relativeDifference(casterPower, targetPower);

        if (diff < -CLASH_TIE_THRESHOLD) {
            return new ClashOutcome(ClashResult.TARGET_IMMUNE, 0L);
        }
        if (Math.abs(diff) <= CLASH_TIE_THRESHOLD) {
            return new ClashOutcome(ClashResult.CLASH_TIE, 0L);
        }

        // Caster é mais forte (diff > CLASH_TIE_THRESHOLD): escala a duração
        // linearmente entre PARTIAL_KNOCKDOWN_MIN_TICKS (na borda do empate)
        // e KNOCKDOWN_DURATION_TICKS (na borda do knockout completo).
        double t = (diff - CLASH_TIE_THRESHOLD) / (CLASH_FULL_KO_THRESHOLD - CLASH_TIE_THRESHOLD);
        t = Math.max(0.0, Math.min(1.0, t)); // clamp também cobre diff >= CLASH_FULL_KO_THRESHOLD

        long duration = PARTIAL_KNOCKDOWN_MIN_TICKS
                + Math.round((KNOCKDOWN_DURATION_TICKS - PARTIAL_KNOCKDOWN_MIN_TICKS) * t);

        ClashResult result = (diff >= CLASH_FULL_KO_THRESHOLD) ? ClashResult.KNOCKOUT_FULL : ClashResult.KNOCKOUT_PARTIAL;
        return new ClashOutcome(result, duration);
    }

    // ------------------------------------------------------------------
    // Clash "grande": disputa de vontades de verdade, igual no anime — os
    // dois travados, raios convergindo pro meio, e um estouro final que
    // empurra os dois pra trás.
    // ------------------------------------------------------------------

    /**
     * Ponto de encontro dos dois haki: o meio do caminho entre caster e
     * alvo, na altura do peito. Usa a posição ATUAL dos dois (não a de
     * quando o golpe começou), então reage direito mesmo que algum tenha se
     * mexido um pouco entre o cast e a resolução.
     */
    private Location getClashMidpoint(Player caster, LivingEntity target) {
        Vector midVec = caster.getLocation().toVector().add(target.getLocation().toVector()).multiply(0.5);
        Location mid = midVec.toLocation(caster.getWorld());
        mid.add(0, CLASH_MIDPOINT_HEIGHT_OFFSET, 0);
        return mid;
    }

    private Location lerp(Location from, Location to, double t) {
        Vector delta = to.toVector().subtract(from.toVector()).multiply(t);
        return from.clone().add(delta);
    }

    /** Empurra a entidade pra longe de um ponto (usado no estouro final e em versões futuras). */
    private void pushAwayFromPoint(LivingEntity entity, Location point, double strength) {
        if (!entity.isValid()) return;

        Vector push = entity.getLocation().toVector().subtract(point.toVector());
        if (push.lengthSquared() < 0.0001) {
            push = new Vector(0, 0, 0);
        } else {
            push.normalize();
        }
        push.setY(0.25);
        entity.setVelocity(push.multiply(strength));
    }

    /**
     * Spawna um raio numa posição, orientado pra "apontar" na direção de
     * {@code towards} — usado pelos pulsos convergindo pro centro da disputa.
     */
    private void spawnConvergingBolt(Location at, Location towards, List<Player> viewers) {
        Vector dir = towards.toVector().subtract(at.toVector());
        if (dir.lengthSquared() < 0.0001) return;
        dir.normalize();

        double horizontalLen = Math.sqrt(dir.getX() * dir.getX() + dir.getZ() * dir.getZ());
        double yawDeg = Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
        double pitchDeg = Math.toDegrees(Math.atan2(dir.getY(), horizontalLen));

        Location loc = at.clone();
        loc.setYaw((float) yawDeg);
        loc.setPitch((float) -pitchDeg);

        spawnAndAnimateBolt(loc, viewers, true, (float) yawDeg, (float) pitchDeg, RANDOM.nextInt(2));
    }

    /**
     * Um "pulso" da disputa: um raio saindo de cada combatente em direção ao
     * ponto de encontro, na altura do peito, mais perto do centro conforme
     * {@code progress} se aproxima de 1.0 — mais uma faísca crescendo no
     * meio, pra dar noção de energia se acumulando.
     */
    private void spawnClashPulse(Player caster, LivingEntity target, List<Player> viewers, double progress) {
        if (!caster.isValid() || !target.isValid()) return;

        Location midpoint = getClashMidpoint(caster, target);
        Location casterChest = caster.getLocation().add(0, CLASH_MIDPOINT_HEIGHT_OFFSET, 0);
        Location targetChest = target.getLocation().add(0, CLASH_MIDPOINT_HEIGHT_OFFSET, 0);

        spawnConvergingBolt(lerp(casterChest, midpoint, progress), midpoint, viewers);
        spawnConvergingBolt(lerp(targetChest, midpoint, progress), midpoint, viewers);

        int particleCount = 4 + (int) Math.round(progress * 16);
        midpoint.getWorld().spawnParticle(Particle.CRIT_MAGIC, midpoint, particleCount, 0.15, 0.15, 0.15, 0.02);
    }

    /** Onda de choque circular saindo do ponto de encontro, no estouro final da disputa. */
    private void spawnClashShockwave(Location center, List<Player> viewers) {
        for (int i = 0; i < CLASH_SHOCKWAVE_BOLT_COUNT; i++) {
            double angleDeg = (360.0 / CLASH_SHOCKWAVE_BOLT_COUNT) * i;
            double rad = Math.toRadians(angleDeg);
            double x = Math.sin(rad) * CLASH_SHOCKWAVE_RADIUS;
            double z = Math.cos(rad) * CLASH_SHOCKWAVE_RADIUS;

            Location edgeLoc = center.clone().add(x, 0, z);
            long delay = i * CLASH_SHOCKWAVE_STAGGER_TICKS;

            // Mesmo espelhamento usado no resto da classe: nega o ângulo pra
            // o raio apontar pra fora do centro em vez de pra dentro.
            Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                    () -> spawnAndAnimateBolt(edgeLoc, viewers, true, (float) -angleDeg, 0f, 0),
                    delay);
        }
    }

    /**
     * Estouro final da disputa: explosão grande no ponto de encontro, onda
     * de choque circular, e só então os dois são soltos e empurrados pra
     * longe com força.
     */
    private void resolveClashClimax(Player caster, LivingEntity target, List<Player> viewers) {
        // Libera o registro de "em disputa" independente de quem ainda tá
        // válido, pra nunca deixar ninguém preso nessa trava por engano.
        playersInActiveClash.remove(caster.getUniqueId());
        playersInActiveClash.remove(target.getUniqueId());

        if (!caster.isValid() || !target.isValid()) return;

        Location midpoint = getClashMidpoint(caster, target);

        spawnExplosionAt(midpoint, viewers, caster.getLocation().getYaw());
        spawnClashShockwave(midpoint, viewers);

        pushAwayFromPoint(caster, midpoint, CLASH_FINAL_KNOCKBACK_STRENGTH);
        pushAwayFromPoint(target, midpoint, CLASH_FINAL_KNOCKBACK_STRENGTH);
    }

    /**
     * Efeito de "empate": em vez de um choque seco, monta uma disputa de
     * vontades de verdade, igual no anime — os dois ficam travados no
     * lugar, raios de cada lado convergem pro meio num cabo de guerra
     * visual, e só no final estoura um choque grande que solta e empurra os
     * dois pra trás.
     */
    private void applyClashTie(Player caster, Location origin, LivingEntity target, long visualOffset) {
        Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(), () -> {
            if (!target.isValid() || !caster.isValid()) return;

            // Evita disparar a cena duas vezes quando os dois lados usaram o
            // Haki quase ao mesmo tempo (cada cast processa o outro como
            // alvo de forma independente) — se qualquer um dos dois já tá
            // no meio de uma disputa, não empilha outra em cima.
            if (playersInActiveClash.contains(caster.getUniqueId())
                    || playersInActiveClash.contains(target.getUniqueId())) {
                return;
            }
            playersInActiveClash.add(caster.getUniqueId());
            playersInActiveClash.add(target.getUniqueId());

            List<Player> viewers = new ArrayList<>(origin.getWorld().getPlayers());

            // Trava os dois no lugar durante toda a disputa — ninguém sai
            // andando no meio de um cabo de guerra de vontades. O freeze
            // termina EXATAMENTE quando o clímax dispara, de propósito.
            freezeManager.freeze(target, CLASH_BUILDUP_TICKS);
            freezeManager.freeze(caster, CLASH_BUILDUP_TICKS);

            // Pulsos de raios convergindo dos dois lados pro ponto médio,
            // com a faísca central crescendo conforme se aproxima do estouro.
            long pulses = Math.max(1, CLASH_BUILDUP_TICKS / CLASH_PULSE_INTERVAL_TICKS);
            for (int i = 0; i < pulses; i++) {
                long delay = i * CLASH_PULSE_INTERVAL_TICKS;
                double progress = (double) (i + 1) / pulses;
                Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                        () -> spawnClashPulse(caster, target, viewers, progress), delay);
            }

            // Estouro final, exatamente quando o freeze acaba.
            Bukkit.getScheduler().runTaskLater(KProfessionsCore.getInstance(),
                    () -> resolveClashClimax(caster, target, viewers), CLASH_BUILDUP_TICKS);
        }, visualOffset);
    }

    // IDs de entidade fake — troque por como você já gera esses IDs no
    // resto do seu projeto (ex.: um contador estático central), isso aqui
    // é só um placeholder simples.
    private static int idCounter = 200_000;
    private static synchronized int nextEntityId() {
        return idCounter++;
    }

}