package Gestion.Clinique.Samake.Assistant;

/** Ce que l'utilisateur veut faire. {@link #UNKNOWN} n'est jamais exécuté : il déclenche le repli guidé. */
public enum Intention {
    CREATE_CONSULTATION("Créer un ticket de consultation"),
    CREATE_PATIENT("Enregistrer un nouveau patient"),
    CREATE_MOTIF("Créer un motif de consultation (tarif)"),
    CREATE_DEPENSE("Saisir une dépense"),
    CREATE_STAFF("Créer un compte du personnel"),
    REPORT_FEEDBACK("Signaler un problème ou une idée à Keneyaso"),
    DECIDE_DEPENSE("Valider, rejeter ou payer une dépense"),
    CHECK_STATUS("Suivre un ticket, une dépense ou l'abonnement"),
    CLINIC_AUDIT("Faire l'audit de la structure"),
    PROMOTER_GUIDE("Guide du promoteur : prochaines étapes"),
    HELP("Trouver un écran ou une fonction de l'application"),
    UNKNOWN("Je n'ai pas compris");

    public final String libelle;

    Intention(String libelle) { this.libelle = libelle; }
}
