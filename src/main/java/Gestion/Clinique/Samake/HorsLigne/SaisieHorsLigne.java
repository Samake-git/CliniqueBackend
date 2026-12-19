package Gestion.Clinique.Samake.HorsLigne;

import java.time.Duration;
import java.time.Instant;

/**
 * Heure réelle d'une saisie faite pendant une coupure et envoyée au retour de la connexion (en-tête {@code X-Saisi-Le}).
 * Elle n'est retenue que si elle est passée et date de moins de 72 heures ; sinon c'est l'heure du serveur.
 */
public final class SaisieHorsLigne {
    static final Duration DELAI_MAX = Duration.ofHours(72);
    private static final ThreadLocal<Instant> SAISI_LE = new ThreadLocal<>();

    private SaisieHorsLigne() {}

    public static Instant maintenant() {
        Instant now = Instant.now();
        Instant s = SAISI_LE.get();
        return s != null && !s.isAfter(now.plusSeconds(60)) && s.isAfter(now.minus(DELAI_MAX)) ? (s.isAfter(now) ? now : s) : now;
    }

    /** Vrai pendant le traitement d'une saisie rejouée après une coupure. */
    public static boolean rejouee() { return SAISI_LE.get() != null; }

    static void poser(Instant i) { SAISI_LE.set(i); }
    static void effacer() { SAISI_LE.remove(); }
}
