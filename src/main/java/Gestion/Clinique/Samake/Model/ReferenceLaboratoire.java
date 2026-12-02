package Gestion.Clinique.Samake.Model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.math.BigDecimal;
import java.util.Locale;

import static Gestion.Clinique.Samake.Model.ReferenceLaboratoire.Classement.*;

@Embeddable
public record ReferenceLaboratoire(
        @Column(length = 100, nullable = false) String parametre,
        @Column(length = 30) String unite,
        @Column(length = 255) String norme,
        @Column(length = 120) String contexte,
        @Enumerated(EnumType.STRING) TypeReference typeReference,
        @Column(length = 32) String borneBasse,
        @Column(length = 32) String borneHaute,
        @Column(length = 32) String critiqueBasse,
        @Column(length = 32) String critiqueHaute,
        @Column(length = 120) String attendu,
        @Column(length = 180) String source) {
    public enum TypeReference { QUANTITATIVE, QUALITATIVE }
    public enum Classement {
        DANS_REFERENCE, BAS, HAUT, HORS_REFERENCE, CRITIQUE_BAS, CRITIQUE_HAUT, A_VERIFIER, NON_CLASSE
    }

    public Classement classer(String valeur) {
        if (typeReference == null) return NON_CLASSE;
        if (typeReference == TypeReference.QUALITATIVE) {
            return normaliser(valeur).equals(normaliser(attendu)) ? DANS_REFERENCE : HORS_REFERENCE;
        }
        BigDecimal nombre = decimal(valeur);
        if (nombre == null) return A_VERIFIER;
        if (comparer(nombre, critiqueBasse) <= 0 && critiqueBasse != null) return CRITIQUE_BAS;
        if (comparer(nombre, critiqueHaute) >= 0 && critiqueHaute != null) return CRITIQUE_HAUT;
        if (comparer(nombre, borneBasse) < 0) return BAS;
        if (comparer(nombre, borneHaute) > 0) return HAUT;
        return DANS_REFERENCE;
    }

    public String libelle() {
        if (typeReference == TypeReference.QUALITATIVE) return attendu;
        if (typeReference == null) return norme;
        if (borneBasse == null) return "≤ " + borneHaute;
        if (borneHaute == null) return "≥ " + borneBasse;
        return borneBasse + " à " + borneHaute;
    }

    public static BigDecimal decimal(String valeur) {
        if (valeur == null || valeur.length() > 32 || !valeur.matches("[+-]?(?:[0-9]+(?:[.,][0-9]+)?|[.,][0-9]+)")) return null;
        return new BigDecimal(valeur.replace(',', '.'));
    }

    private static int comparer(BigDecimal nombre, String borne) {
        return borne == null ? 0 : nombre.compareTo(decimal(borne));
    }

    private static String normaliser(String valeur) {
        return valeur.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
