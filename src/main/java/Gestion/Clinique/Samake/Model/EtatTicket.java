package Gestion.Clinique.Samake.Model;

/**
 * Cycle d'un ticket côté médecin, sans ambiguïté : en attente → pris en charge (un seul médecin) → en consultation → traité.
 * Les codes stockés restent ceux des données existantes (« En cours » = pris en charge, « Traiter » = traité).
 */
public final class EtatTicket {
    public static final String EN_ATTENTE = "En Attente";
    public static final String PRIS_EN_CHARGE = "En cours";
    public static final String EN_CONSULTATION = "En consultation";
    public static final String TRAITE = "Traiter";

    private EtatTicket() {}

    public static boolean enAttente(String etat) { return etat == null || etat.isBlank() || EN_ATTENTE.equalsIgnoreCase(etat); }

    /** Libellé affiché, le même partout (accueil, tableau de bord, assistant). */
    public static String libelle(String etat) {
        if (enAttente(etat)) return "En attente";
        return switch (etat) {
            case PRIS_EN_CHARGE -> "Pris en charge";
            case EN_CONSULTATION -> "En consultation";
            case TRAITE -> "Traité";
            default -> etat;
        };
    }
}
