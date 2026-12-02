package Gestion.Clinique.Samake.Model;

public enum ModuleStructure {
    ACCUEIL, CONSULTATIONS, LABORATOIRE, PHARMACIE, RENDEZ_VOUS;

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
