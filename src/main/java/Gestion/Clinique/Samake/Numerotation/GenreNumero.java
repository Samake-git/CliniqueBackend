package Gestion.Clinique.Samake.Numerotation;

/** Séries de numéros. Chaque structure a les siennes, qui commencent à 1. */
public enum GenreNumero {
    TICKET("Ticket"), CONSULTATION("Consultation"), ORDONNANCE("Prescription"), ANALYSE("Analyse"), FACTURE("Facture"),
    REGLEMENT("ReglementFacture"), RECU("RecuCaisse"), DEPENSE("Depense"), SESSION_CAISSE("SessionCaisse"), SEJOUR("Sejour"),
    REEDUCATION("ProgrammeReeducation"), DOCUMENT("DocumentMedical"), RECU_KINE("ReglementReeducation");

    /** Nom de l'entité JPA numérotée. */
    final String entite;

    GenreNumero(String entite) { this.entite = entite; }
}
