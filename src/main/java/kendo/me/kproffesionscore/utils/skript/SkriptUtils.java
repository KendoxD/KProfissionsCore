package kendo.me.kproffesionscore.utils.skript;

import ch.njol.skript.variables.Variables;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public class SkriptUtils {

    /**
     * Obtém o valor de uma variável do Skript associada ao jogador.
     * No formato {nome.%player%}.
     */
    public static double getSkriptVariable(@NotNull Player player, @NotNull String variableName) {
        Object var = Variables.getVariable(variableName + "." + player.getName(), null, false);
        if (var instanceof Number) {
            return ((Number) var).doubleValue();
        }
        return 0.0;
    }

    public static void setVariable(@NotNull Player player, @NotNull String varName, double value) {
        Variables.setVariable(varName + "." + player.getName(), value, null, false);
    }


    /**
     * Calcula a forca final com modos / formas
     * @param player
     * @return o str final do player
     */
    public static double getFinalStrength(@NotNull Player player) {
        double str = getSkriptVariable(player, "str"); //
        double modosStr = getSkriptVariable(player, "modos.str"); //
        double formasStr = getSkriptVariable(player, "formas.str"); //

        // Se formas.str não estiver setado
        if (formasStr <= 0) formasStr = 1;

        return (str + modosStr) * formasStr;
    }

    /**
     *  Obtém a Vitalidade Final para cálculos de HP.
     *  Fórmula: (vit + modos.vit) * formas.vit
     *  @param player
     */
    public static double getFinalVitality(@NotNull Player player) {
        double vit = getSkriptVariable(player, "vit"); //
        double modosVit = getSkriptVariable(player, "modos.vit"); //
        double formasVit = getSkriptVariable(player, "formas.vit"); //

        if (formasVit <= 0) formasVit = 1;

        return (vit + modosVit) * formasVit; //
    }

    /**
     * Calcula a Inteligência final com modos / formas.
     * Fórmula: (int + modos.int) * formas.int
     * Usada, entre outras coisas, como o principal componente do Poder de
     * Haki (ver classe HakiPower) — na lore, Haoshoku Haki é ligado à força
     * de vontade/espírito, então INT pesa mais que os outros status ali.
     * @param player
     */
    public static double getFinalIntelligence(@NotNull Player player) {
        double intel = getSkriptVariable(player, "int");
        double modosInt = getSkriptVariable(player, "modos.int");
        double formasInt = getSkriptVariable(player, "formas.int");

        if (formasInt <= 0) formasInt = 1;

        return (intel + modosInt) * formasInt;
    }

    /**
     * Calcula a Destreza final com modos / formas.
     * Fórmula: (dex + modos.dex) * formas.dex
     * @param player
     */
    public static double getFinalDexterity(@NotNull Player player) {
        double dex = getSkriptVariable(player, "dex");
        double modosDex = getSkriptVariable(player, "modos.dex");
        double formasDex = getSkriptVariable(player, "formas.dex");

        if (formasDex <= 0) formasDex = 1;

        return (dex + modosDex) * formasDex;
    }
}