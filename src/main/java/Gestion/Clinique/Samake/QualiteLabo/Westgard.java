package Gestion.Clinique.Samake.QualiteLabo;

import Gestion.Clinique.Samake.QualiteLabo.MesureControle.Statut;

import java.util.ArrayList;
import java.util.List;

/**
 * Règles multiples de Westgard appliquées à la série d’un même matériel de contrôle (même lot, même niveau, même appareil).
 * 1-2s est une alerte ; 1-3s, 2-2s, R-4s, 4-1s et 10x rejettent la série. Les passages déjà rejetés ne comptent pas
 * dans l’historique, comme dans la pratique courante (ils ont été corrigés et repassés).
 */
public final class Westgard {
    private Westgard() {}

    public record Evaluation(Statut statut, List<String> regles) {}

    /** @param historique écarts réduits des passages précédents non rejetés, du plus ancien au plus récent. */
    public static Evaluation evaluer(double z, List<Double> historique) {
        List<String> regles = new ArrayList<>();
        int n = historique.size();
        Double precedent = n > 0 ? historique.get(n - 1) : null;
        if (Math.abs(z) > 3) regles.add("1-3s");
        if (precedent != null && ((z > 2 && precedent > 2) || (z < -2 && precedent < -2))) regles.add("2-2s");
        if (precedent != null && ((z > 2 && precedent < -2) || (z < -2 && precedent > 2))) regles.add("R-4s");
        if (n >= 3 && memeCote(z, historique.subList(n - 3, n), 1)) regles.add("4-1s");
        if (n >= 9 && memeCote(z, historique.subList(n - 9, n), 0)) regles.add("10x");
        if (!regles.isEmpty()) return new Evaluation(Statut.REJETE, regles);
        if (Math.abs(z) > 2) return new Evaluation(Statut.ALERTE, List.of("1-2s"));
        return new Evaluation(Statut.ACCEPTE, List.of());
    }

    private static boolean memeCote(double z, List<Double> precedents, double seuil) {
        boolean haut = z > seuil, bas = z < -seuil;
        if (!haut && !bas) return false;
        for (double valeur : precedents) {
            if (haut && !(valeur > seuil)) return false;
            if (bas && !(valeur < -seuil)) return false;
        }
        return true;
    }
}
