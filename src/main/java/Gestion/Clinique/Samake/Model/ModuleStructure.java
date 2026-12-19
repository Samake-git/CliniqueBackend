package Gestion.Clinique.Samake.Model;

public enum ModuleStructure {
    ACCUEIL("Accueil et caisse", "Entrée des patients, tickets, triage et encaissements", "ticket", "tickets"),
    CONSULTATIONS("Consultations", "Consultations médicales et prescriptions", "consultation", "consultations"),
    LABORATOIRE("Laboratoire", "Demandes d’analyses, résultats, validation et références", "analyse", "analyses"),
    PHARMACIE("Pharmacie", "Lots, stock et délivrances d’ordonnances", "délivrance", "délivrances"),
    RENDEZ_VOUS("Rendez-vous", "Planning des médecins et prise de rendez-vous", "rendez-vous", "rendez-vous"),
    HOSPITALISATION("Hospitalisation", "Services, chambres, lits, admissions et séjours", "séjour", "séjours"),
    ASSURANCES("Assurances et tiers payant", "Organismes, conventions, prises en charge et bordereaux", "prise en charge",
            "prises en charge"),
    SOINS("Soins infirmiers", "Plan de soins, administrations, constantes et transmissions", "administration", "administrations"),
    MATERNITE("Maternité", "Suivi prénatal, accouchements, nouveau-nés et suites de couches", "acte de maternité", "actes de maternité"),
    REEDUCATION("Rééducation et kinésithérapie", "Programmes de rééducation, planning des séances, bilans et forfaits", "programme de rééducation",
            "programmes de rééducation");

    private final String libelle;
    private final String description;
    private final String unite;
    private final String unites;

    ModuleStructure(String libelle, String description, String unite, String unites) {
        this.libelle = libelle;
        this.description = description;
        this.unite = unite;
        this.unites = unites;
    }

    public String libelle() { return libelle; }
    public String description() { return description; }
    /** Unité comptée pour la facturation à l'usage (un ticket, une consultation…). */
    public String unite() { return unite; }
    public String unites() { return unites; }

    public static ModuleStructure forPermission(String permission) {
        return switch (permission.substring(0, permission.indexOf('.'))) {
            case "ACCUEIL", "CAISSE", "TRIAGE" -> ACCUEIL;
            case "CONSULTATIONS", "PRESCRIPTIONS", "DOSSIER" -> CONSULTATIONS;
            case "LABORATOIRE" -> LABORATOIRE;
            case "PHARMACIE" -> PHARMACIE;
            case "RENDEZ_VOUS" -> RENDEZ_VOUS;
            case "HOSPITALISATION" -> HOSPITALISATION;
            case "ASSURANCES" -> ASSURANCES;
            case "SOINS" -> SOINS;
            // La vaccination des enfants (PEV) fait partie du module Maternité.
            case "MATERNITE", "VACCINATION" -> MATERNITE;
            case "REEDUCATION" -> REEDUCATION;
            default -> null;
        };
    }
}
