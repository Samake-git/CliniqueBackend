package Gestion.Clinique.Samake.Model;

/** États d'un rendez-vous, identiques partout. {@link #lire} accepte les anciens libellés (« Valider », « Annuler »…). */
public final class StatutRendezVous {
    public static final String EN_ATTENTE = "En attente";
    public static final String CONFIRME = "Confirmé";
    public static final String VENU = "Venu";
    public static final String ABSENT = "Absent";
    public static final String ANNULE = "Annulé";
    /** États qui n'occupent plus l'heure du médecin. */
    public static final java.util.List<String> LIBERENT = java.util.List.of(ANNULE, "Annuler", "Rejeté");

    /** Déjà venus, absents ou annulés : ils ne pèsent plus dans la journée du médecin. */
    public static final java.util.List<String> NON_ATTENDUS = java.util.List.of(ANNULE, "Annuler", "Rejeté", VENU, ABSENT);

    private StatutRendezVous() {}

    public static String lire(String statut) {
        if (statut == null || statut.isBlank()) return EN_ATTENTE;
        return switch (statut) {
            case "Valider", "Approuvé" -> CONFIRME;
            case "Annuler", "Rejeté" -> ANNULE;
            default -> statut;
        };
    }

    /** Le patient est encore attendu. */
    public static boolean attendu(String statut) {
        String s = lire(statut);
        return EN_ATTENTE.equals(s) || CONFIRME.equals(s);
    }
}
