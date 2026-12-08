package Gestion.Clinique.Samake.Abonnement;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Passerelle choisie par {@code keneyaso.paiement.mobile-money.mode} :
 * <ul>
 *   <li>{@code desactive} (par défaut) : le paiement en ligne est indisponible, la plateforme enregistre
 *   les règlements reçus (espèces, virement) ;</li>
 *   <li>{@code simulation} : démonstration sans débit réel, la validation se fait depuis l'écran.
 *   À ne jamais activer en production.</li>
 * </ul>
 * Un opérateur réel (Orange Money, Moov Money ou un agrégateur) se branche en implémentant
 * {@link PasserelleMobileMoney} et en envoyant ses confirmations signées à
 * {@code POST /api/paiements/notifications/mobile-money}.
 */
@Component
public class PasserelleMobileMoneyConfiguree implements PasserelleMobileMoney {
    private final Mode mode;
    private final Map<String, Etat> decisionsSimulees = new ConcurrentHashMap<>();

    public PasserelleMobileMoneyConfiguree(@Value("${keneyaso.paiement.mobile-money.mode:desactive}") String mode) {
        this.mode = switch (mode.trim().toLowerCase(Locale.ROOT)) {
            case "simulation" -> Mode.SIMULATION;
            case "desactive", "" -> Mode.DESACTIVE;
            default -> throw new IllegalArgumentException("keneyaso.paiement.mobile-money.mode inconnu : " + mode);
        };
    }

    @Override
    public Mode mode() { return mode; }

    @Override
    public Reponse initier(Demande demande) {
        if (mode != Mode.SIMULATION) throw new IllegalStateException("Paiement Mobile Money indisponible");
        decisionsSimulees.put(demande.referenceInterne(), Etat.EN_ATTENTE);
        String code = demande.operateur() == PaiementAbonnement.Moyen.ORANGE_MONEY ? "#144#" : "*155#";
        return new Reponse(Etat.EN_ATTENTE, "SIM-" + demande.referenceInterne(),
            "Mode démonstration : aucun débit réel. En production, le payeur valide avec son code secret (" + code + ").",
            null);
    }

    @Override
    public Reponse verifier(String referenceInterne, String referenceOperateur) {
        if (mode != Mode.SIMULATION) return new Reponse(Etat.EN_ATTENTE, referenceOperateur, null, null);
        Etat etat = decisionsSimulees.getOrDefault(referenceInterne, Etat.EN_ATTENTE);
        return new Reponse(etat, referenceOperateur, null, etat == Etat.ECHOUE ? "Paiement refusé (simulation)." : null);
    }

    /** Simule la décision du payeur sur son téléphone (mode simulation uniquement). */
    public void simulerDecision(String referenceInterne, boolean accepte) {
        if (mode != Mode.SIMULATION) throw new IllegalStateException("Simulation désactivée");
        decisionsSimulees.put(referenceInterne, accepte ? Etat.REUSSI : Etat.ECHOUE);
    }
}
