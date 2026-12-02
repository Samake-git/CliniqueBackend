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
    PHARMACIE_READ, PHARMACIE_CREATE, PHARMACIE_UPDATE, PHARMACIE_STOCK;

    public String code() {
        int separator = name().lastIndexOf('_');
        return name().substring(0, separator) + "." + name().substring(separator + 1);
    }

    public static Optional<Permission> fromCode(String code) {
        return Arrays.stream(values()).filter(permission -> permission.code().equals(code)).findFirst();
    }

    public static Set<Permission> defaultsForRole(String role) {
        if (role == null) {
            return Set.of();
        }
        return switch (role) {
            case "ADMIN" -> EnumSet.allOf(Permission.class);
            case "RECEPTIONNISTE" -> EnumSet.of(
                    ACCUEIL_READ, ACCUEIL_CREATE, ACCUEIL_UPDATE, ACCUEIL_DELETE,
                    PATIENTS_READ, CAISSE_READ, CAISSE_CREATE, CAISSE_UPDATE);
            case "MEDECIN" -> EnumSet.of(
                    ACCUEIL_READ, ACCUEIL_UPDATE,
                    TRIAGE_READ,
                    PATIENTS_READ, PATIENTS_CREATE, PATIENTS_UPDATE, PATIENTS_DELETE,
                    CONSULTATIONS_READ, CONSULTATIONS_CREATE, CONSULTATIONS_UPDATE, CONSULTATIONS_DELETE,
                    PRESCRIPTIONS_READ, PRESCRIPTIONS_CREATE, PRESCRIPTIONS_UPDATE, PRESCRIPTIONS_DELETE,
                    LABORATOIRE_READ, LABORATOIRE_CREATE, LABORATOIRE_UPDATE,
                    RENDEZ_VOUS_READ, RENDEZ_VOUS_CREATE, RENDEZ_VOUS_UPDATE, RENDEZ_VOUS_DELETE);
            case "LABORANTIN" -> EnumSet.of(PATIENTS_READ,
                    LABORATOIRE_READ, LABORATOIRE_CREATE, LABORATOIRE_UPDATE, LABORATOIRE_DELETE);
            default -> Set.of();
        };
    }
}
