package Gestion.Clinique.Samake.Abonnement;

/**
 * Point d'entrée vers l'opérateur (ou l'agrégateur) Mobile Money.
 * Le débit n'est jamais considéré comme acquis sur la parole du navigateur : seule une réponse de
 * {@link #verifier} ou une notification signée de l'opérateur peut valider un paiement.
 */
public interface PasserelleMobileMoney {
    enum Mode { DESACTIVE, SIMULATION }
    enum Etat { EN_ATTENTE, REUSSI, ECHOUE }

    record Demande(String referenceInterne, long montant, String devise, String telephone,
                   PaiementAbonnement.Moyen operateur, String libelle) {}

    record Reponse(Etat etat, String referenceOperateur, String instructions, String message) {}

    Mode mode();

    default boolean disponible() { return mode() != Mode.DESACTIVE; }

    /** Demande à l'opérateur d'envoyer la demande de validation (code secret) sur le téléphone du payeur. */
    Reponse initier(Demande demande);

    /** Interroge l'opérateur sur l'état d'une transaction déjà initiée. */
    Reponse verifier(String referenceInterne, String referenceOperateur);
}
