package Gestion.Clinique.Samake.Assistant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Limitation du débit par utilisateur (seau à jetons) : {@code parMinute} requêtes par minute, rafale comprise.
 * Au-delà, l'API répond 429. Table bornée : les seaux pleins (inactifs) sont purgés quand elle grossit.
 */
@Component
public class LimiteurDebit {
    private static final int SEAUX_MAX = 20_000;

    private final ConcurrentHashMap<String, Seau> seaux = new ConcurrentHashMap<>();
    private final double capacite;
    private final double parNanoseconde;

    public LimiteurDebit(@Value("${keneyaso.assistant.requetes-par-minute:${KENEYASO_ASSISTANT_DEBIT_PAR_MINUTE:30}}") int parMinute) {
        if (parMinute < 1) throw new IllegalArgumentException("Débit de l'assistant invalide");
        this.capacite = parMinute;
        this.parNanoseconde = parMinute / 60e9;
    }

    private static final class Seau {
        double jetons;
        long dernier;
        Seau(double jetons, long dernier) { this.jetons = jetons; this.dernier = dernier; }
    }

    public boolean autoriser(String cle) {
        long t = System.nanoTime();
        if (seaux.size() > SEAUX_MAX) seaux.values().removeIf(s -> s.jetons + (t - s.dernier) * parNanoseconde >= capacite);
        Seau seau = seaux.computeIfAbsent(cle, k -> new Seau(capacite, t));
        synchronized (seau) {
            seau.jetons = Math.min(capacite, seau.jetons + (t - seau.dernier) * parNanoseconde);
            seau.dernier = t;
            if (seau.jetons < 1) return false;
            seau.jetons -= 1;
            return true;
        }
    }
}
