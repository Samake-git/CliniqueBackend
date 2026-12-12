package Gestion.Clinique.Samake.SecurityConfig;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

public enum Permission {
    ACCUEIL_READ, ACCUEIL_CREATE, ACCUEIL_UPDATE, ACCUEIL_DELETE,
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
    DEPENSES_READ, DEPENSES_CREATE, DEPENSES_VALIDER, DEPENSES_PAYER;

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
                    ACCUEIL_READ, ACCUEIL_CREATE, ACCUEIL_UPDATE, ACCUEIL_DELETE,
                    PATIENTS_READ, CAISSE_READ, CAISSE_CREATE,
                    HOSPITALISATION_READ, HOSPITALISATION_CREATE,
                    ASSURANCES_READ, ASSURANCES_CREATE,
                    REEDUCATION_READ);
            case "MEDECIN" -> EnumSet.of(
                    ACCUEIL_READ, ACCUEIL_UPDATE,
                    TRIAGE_READ,
                    DOSSIER_READ, DOSSIER_CREATE, DOSSIER_UPDATE,
                    PATIENTS_READ, PATIENTS_CREATE, PATIENTS_UPDATE, PATIENTS_DELETE,
                    CONSULTATIONS_READ, CONSULTATIONS_CREATE, CONSULTATIONS_UPDATE, CONSULTATIONS_DELETE,
                    PRESCRIPTIONS_READ, PRESCRIPTIONS_CREATE, PRESCRIPTIONS_UPDATE, PRESCRIPTIONS_DELETE,
                    LABORATOIRE_READ, LABORATOIRE_CREATE, LABORATOIRE_UPDATE,
                    RENDEZ_VOUS_READ, RENDEZ_VOUS_CREATE, RENDEZ_VOUS_UPDATE, RENDEZ_VOUS_DELETE,
                    HOSPITALISATION_READ, HOSPITALISATION_CREATE, HOSPITALISATION_UPDATE,
                    ASSURANCES_READ,
                    SOINS_READ, SOINS_CREATE, SOINS_PRESCRIRE,
                    MATERNITE_READ, MATERNITE_CREATE, MATERNITE_UPDATE,
                    REEDUCATION_READ, REEDUCATION_CREATE, REEDUCATION_UPDATE);
            case "INFIRMIER" -> EnumSet.of(
                    ACCUEIL_READ, PATIENTS_READ,
                    TRIAGE_READ, TRIAGE_CREATE, TRIAGE_UPDATE,
                    DOSSIER_READ,
                    HOSPITALISATION_READ,
                    SOINS_READ, SOINS_CREATE,
                    MATERNITE_READ);
            case "SAGE_FEMME" -> EnumSet.of(
                    ACCUEIL_READ, PATIENTS_READ, PATIENTS_CREATE,
                    TRIAGE_READ, TRIAGE_CREATE, TRIAGE_UPDATE,
                    DOSSIER_READ, DOSSIER_CREATE,
                    HOSPITALISATION_READ, HOSPITALISATION_CREATE,
                    SOINS_READ, SOINS_CREATE,
                    MATERNITE_READ, MATERNITE_CREATE, MATERNITE_UPDATE);
            case "KINESITHERAPEUTE" -> EnumSet.of(
                    ACCUEIL_READ, PATIENTS_READ, PATIENTS_CREATE,
                    DOSSIER_READ,
                    REEDUCATION_READ, REEDUCATION_CREATE, REEDUCATION_UPDATE);
            case "CAISSIER" -> EnumSet.of(
                    PATIENTS_READ, ACCUEIL_READ,
                    CAISSE_READ, CAISSE_CREATE, CAISSE_FACTURER,
                    ASSURANCES_READ, ASSURANCES_CREATE,
                    DEPENSES_READ, DEPENSES_CREATE, DEPENSES_PAYER);
            case "COMPTABLE" -> EnumSet.of(
                    CAISSE_READ, ASSURANCES_READ,
                    DEPENSES_READ, DEPENSES_CREATE, DEPENSES_PAYER);
            case "PHARMACIEN" -> EnumSet.of(PATIENTS_READ,
                    PHARMACIE_READ, PHARMACIE_CREATE, PHARMACIE_UPDATE, PHARMACIE_STOCK);
            case "LABORANTIN" -> EnumSet.of(PATIENTS_READ,
                    LABORATOIRE_READ, LABORATOIRE_CREATE, LABORATOIRE_UPDATE, LABORATOIRE_DELETE);
            default -> Set.of();
        };
    }
}
