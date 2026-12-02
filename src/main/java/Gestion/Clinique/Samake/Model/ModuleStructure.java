package Gestion.Clinique.Samake.Model;

public enum ModuleStructure {
    ACCUEIL("Accueil et caisse", "Entrée des patients, tickets, triage et encaissements"),
    CONSULTATIONS("Consultations", "Consultations médicales et prescriptions"),
    LABORATOIRE("Laboratoire", "Demandes d’analyses, résultats, validation et références"),
    PHARMACIE("Pharmacie", "Lots, stock et délivrances d’ordonnances"),
    RENDEZ_VOUS("Rendez-vous", "Planning des médecins et prise de rendez-vous");

    private final String libelle;
    private final String description;

    ModuleStructure(String libelle, String description) {
        this.libelle = libelle;
        this.description = description;
    }

    public String libelle() { return libelle; }
    public String description() { return description; }

    public static ModuleStructure forPermission(String permission) {
        return switch (permission.substring(0, permission.indexOf('.'))) {
            case "ACCUEIL", "CAISSE", "TRIAGE" -> ACCUEIL;
            case "CONSULTATIONS", "PRESCRIPTIONS" -> CONSULTATIONS;
            case "LABORATOIRE" -> LABORATOIRE;
            case "PHARMACIE" -> PHARMACIE;
            case "RENDEZ_VOUS" -> RENDEZ_VOUS;
            default -> null;
        };
    }
}
