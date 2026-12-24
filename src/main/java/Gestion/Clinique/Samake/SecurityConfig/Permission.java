package Gestion.Clinique.Samake.SecurityConfig;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

public enum Permission {
    ACCUEIL_READ, ACCUEIL_CREATE, ACCUEIL_UPDATE, ACCUEIL_DELETE, ACCUEIL_MOTIFS,
    PATIENTS_READ, PATIENTS_CREATE, PATIENTS_UPDATE, PATIENTS_DELETE,
    CONSULTATIONS_READ, CONSULTATIONS_CREATE, CONSULTATIONS_UPDATE, CONSULTATIONS_DELETE,
    PRESCRIPTIONS_READ, PRESCRIPTIONS_CREATE, PRESCRIPTIONS_UPDATE, PRESCRIPTIONS_DELETE,
    LABORATOIRE_READ, LABORATOIRE_CREATE, LABORATOIRE_UPDATE, LABORATOIRE_DELETE, LABORATOIRE_VALIDER,
    RENDEZ_VOUS_READ, RENDEZ_VOUS_CREATE, RENDEZ_VOUS_UPDATE, RENDEZ_VOUS_DELETE,
    CAISSE_READ, CAISSE_CREATE, CAISSE_UPDATE, CAISSE_FACTURER,
    TRIAGE_READ, TRIAGE_CREATE, TRIAGE_UPDATE,
    DOSSIER_READ, DOSSIER_CREATE, DOSSIER_UPDATE,
    PHARMACIE_READ, PHARMACIE_CREATE, PHARMACIE_UPDATE, PHARMACIE_STOCK,
    HOSPITALISATION_READ, HOSPITALISATION_CREATE, HOSPITALISATION_UPDATE, HOSPITALISATION_GERER,
    ASSURANCES_READ, ASSURANCES_CREATE, ASSURANCES_GERER,
    SOINS_READ, SOINS_CREATE, SOINS_PRESCRIRE,
    MATERNITE_READ, MATERNITE_CREATE, MATERNITE_UPDATE,
    REEDUCATION_READ, REEDUCATION_CREATE, REEDUCATION_UPDATE,
    DEPENSES_READ, DEPENSES_CREATE, DEPENSES_VALIDER, DEPENSES_PAYER,
    VACCINATION_READ, VACCINATION_CREATE, VACCINATION_UPDATE,
    RAPPORTS_READ;

    public String code() {
        int separator = name().lastIndexOf('_');
        return name().substring(0, separator) + "." + name().substring(separator + 1);
    }

    public static Optional<Permission> fromCode(String code) {
        return Arrays.stream(values()).filter(permission -> permission.code().equals(code)).findFirst();
    }

    /** Rôles de soins ou de service : ils créent ce qui est dû, mais tout se paie à la caisse. */
    public static final Set<String> ROLES_SANS_CAISSE = Set.of("MEDECIN", "INFIRMIER", "SAGE_FEMME", "KINESITHERAPEUTE", "LABORANTIN", "PHARMACIEN");

    /**
     * Droits qu'un rôle ne peut jamais recevoir, même par personnalisation : le réceptionniste encaisse mais n'annule pas
     * un encaissement (CAISSE.UPDATE) ; les rôles de soins et de service n'encaissent jamais (tout se paie à la caisse)
     * et ne décaissent pas non plus (le paiement d'une dépense revient à la caisse ou à la comptabilité).
     */
    public static boolean interditPourRole(Permission permission, String role) {
        if (permission == CAISSE_UPDATE && "RECEPTIONNISTE".equals(role)) return true;
        if (permission == LABORATOIRE_VALIDER && !"LABORANTIN".equals(role) && !"ADMIN".equals(role)) return true;
        // Le médecin ne saisit pas de résultat par défaut ; la direction peut le lui accorder (LABORATOIRE.UPDATE) dans
        // « Droits d'accès ». La validation biologique reste au laboratoire (règle ci-dessus).
        if ("MEDECIN".equals(role) && (permission == MATERNITE_READ || permission == MATERNITE_CREATE
                || permission == MATERNITE_UPDATE)) return true;
        return ROLES_SANS_CAISSE.contains(role)
                && (permission == CAISSE_CREATE || permission == CAISSE_UPDATE || permission == CAISSE_FACTURER || permission == DEPENSES_PAYER);
    }

    public static Set<Permission> defaultsForRole(String role) {
        if (role == null) {
            return Set.of();
        }
        return switch (role) {
            case "ADMIN" -> EnumSet.allOf(Permission.class);
            case "RECEPTIONNISTE" -> EnumSet.of(
                    ACCUEIL_READ, ACCUEIL_CREATE, ACCUEIL_UPDATE, ACCUEIL_DELETE, ACCUEIL_MOTIFS,
                    PATIENTS_READ, PATIENTS_CREATE, PATIENTS_UPDATE, CAISSE_READ, CAISSE_CREATE,
                    HOSPITALISATION_READ, HOSPITALISATION_CREATE,
                    ASSURANCES_READ, ASSURANCES_CREATE,
                    REEDUCATION_READ, VACCINATION_READ,
                    // L'accueil tient l'agenda des médecins : prendre, déplacer, annuler, rappeler, noter l'arrivée.
                    RENDEZ_VOUS_READ, RENDEZ_VOUS_CREATE, RENDEZ_VOUS_UPDATE, RENDEZ_VOUS_DELETE);
            // Le médecin : ce qui lui est propre (consulter, prescrire, demander des analyses, hospitaliser, ses rendez-vous),
            // sans créer de motif de consultation (ACCUEIL.MOTIFS) ni saisir de résultat (LABORATOIRE.UPDATE), sauf accord de la direction.
            // Il lit le résultat de ses demandes une fois validé par le laboratoire et payé à la caisse.
            // plus la prise des constantes, faite par le médecin dans certaines structures.
            case "MEDECIN" -> EnumSet.of(
                    ACCUEIL_READ, ACCUEIL_UPDATE,
                    TRIAGE_READ, TRIAGE_CREATE, TRIAGE_UPDATE,
                    DOSSIER_READ, DOSSIER_CREATE, DOSSIER_UPDATE,
                    PATIENTS_READ, PATIENTS_CREATE, PATIENTS_UPDATE,
                    CONSULTATIONS_READ, CONSULTATIONS_CREATE, CONSULTATIONS_UPDATE,
                    PRESCRIPTIONS_READ, PRESCRIPTIONS_CREATE, PRESCRIPTIONS_UPDATE,
                    LABORATOIRE_READ, LABORATOIRE_CREATE,
                    RENDEZ_VOUS_READ, RENDEZ_VOUS_CREATE, RENDEZ_VOUS_UPDATE, RENDEZ_VOUS_DELETE,
                    HOSPITALISATION_READ, HOSPITALISATION_CREATE, HOSPITALISATION_UPDATE,
                    SOINS_READ, SOINS_PRESCRIRE,
                    REEDUCATION_READ, REEDUCATION_CREATE);
            case "INFIRMIER" -> EnumSet.of(
                    ACCUEIL_READ, PATIENTS_READ,
                    TRIAGE_READ, TRIAGE_CREATE, TRIAGE_UPDATE,
                    DOSSIER_READ,
                    HOSPITALISATION_READ,
                    SOINS_READ, SOINS_CREATE,
                    MATERNITE_READ,
                    VACCINATION_READ, VACCINATION_CREATE, VACCINATION_UPDATE);
            case "SAGE_FEMME" -> EnumSet.of(
                    ACCUEIL_READ, PATIENTS_READ, PATIENTS_CREATE,
                    TRIAGE_READ, TRIAGE_CREATE, TRIAGE_UPDATE,
                    DOSSIER_READ, DOSSIER_CREATE,
                    HOSPITALISATION_READ, HOSPITALISATION_CREATE,
                    SOINS_READ, SOINS_CREATE,
                    MATERNITE_READ, MATERNITE_CREATE, MATERNITE_UPDATE,
                    // Elle demande elle-même le bilan prénatal et ne suit que ses propres demandes.
                    LABORATOIRE_READ, LABORATOIRE_CREATE,
                    RENDEZ_VOUS_READ, RENDEZ_VOUS_CREATE, RENDEZ_VOUS_UPDATE, RENDEZ_VOUS_DELETE,
                    VACCINATION_READ, VACCINATION_CREATE, VACCINATION_UPDATE);
            case "KINESITHERAPEUTE" -> EnumSet.of(
                    ACCUEIL_READ, PATIENTS_READ, PATIENTS_CREATE,
                    DOSSIER_READ,
                    REEDUCATION_READ, REEDUCATION_CREATE, REEDUCATION_UPDATE);
            // La caisse peut aussi accueillir : créer le ticket et corriger l'identité du patient (tracé dans le journal),
            // sans consultation ni dossier médical.
            case "CAISSIER" -> EnumSet.of(
                    PATIENTS_READ, PATIENTS_CREATE, PATIENTS_UPDATE, ACCUEIL_READ, ACCUEIL_CREATE, ACCUEIL_UPDATE,
                    CAISSE_READ, CAISSE_CREATE, CAISSE_FACTURER,
                    ASSURANCES_READ, ASSURANCES_CREATE,
                    DEPENSES_READ, DEPENSES_CREATE, DEPENSES_PAYER);
            case "COMPTABLE" -> EnumSet.of(
                    CAISSE_READ, ASSURANCES_READ,
                    DEPENSES_READ, DEPENSES_CREATE, DEPENSES_PAYER);
            case "PHARMACIEN" -> EnumSet.of(PATIENTS_READ,
                    PHARMACIE_READ, PHARMACIE_CREATE, PHARMACIE_UPDATE, PHARMACIE_STOCK);
            case "LABORANTIN" -> EnumSet.of(PATIENTS_READ,
                    LABORATOIRE_READ, LABORATOIRE_CREATE, LABORATOIRE_UPDATE, LABORATOIRE_DELETE, LABORATOIRE_VALIDER);
            default -> Set.of();
        };
    }
}
