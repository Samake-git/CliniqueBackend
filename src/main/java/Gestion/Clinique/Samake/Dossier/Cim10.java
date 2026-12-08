package Gestion.Clinique.Samake.Dossier;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.text.Normalizer;
import java.util.Locale;

/** Référentiel CIM-10 commun à toute la plateforme (pas de structure : comme les tarifs des modules). */
@Entity
@Table(name = "cim10", indexes = @Index(name = "ix_cim10_recherche", columnList = "recherche"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Cim10 {
    @Id
    @Column(length = 10)
    private String code;
    @Column(nullable = false, length = 255)
    private String libelle;
    /** Code et libellé en minuscules sans accents, pour une recherche tolérante (« diabete », « b54 »). */
    @Column(nullable = false, length = 280)
    private String recherche;

    Cim10(String code, String libelle) {
        this.code = code;
        this.libelle = libelle;
        this.recherche = normaliser(code + " " + libelle);
    }

    /** Chapitre de la CIM-10 auquel appartient le code, pour regrouper et colorer l'affichage. */
    public String getChapitre() {
        return chapitre(code);
    }

    static String normaliser(String texte) {
        return Normalizer.normalize(texte, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).strip();
    }

    static String chapitre(String code) {
        if (code == null || code.length() < 3) return "Autre";
        char lettre = code.charAt(0);
        int nombre;
        try {
            nombre = Integer.parseInt(code.substring(1, 3));
        } catch (NumberFormatException e) {
            return "Autre";
        }
        return switch (lettre) {
            case 'A', 'B' -> "Maladies infectieuses et parasitaires";
            case 'C' -> "Tumeurs";
            case 'D' -> nombre < 50 ? "Tumeurs" : "Sang et immunité";
            case 'E' -> "Endocrinologie, nutrition, métabolisme";
            case 'F' -> "Troubles mentaux";
            case 'G' -> "Système nerveux";
            case 'H' -> nombre < 60 ? "Œil" : "Oreille";
            case 'I' -> "Appareil circulatoire";
            case 'J' -> "Appareil respiratoire";
            case 'K' -> "Appareil digestif";
            case 'L' -> "Peau";
            case 'M' -> "Ostéo-articulaire";
            case 'N' -> "Appareil génito-urinaire";
            case 'O' -> "Grossesse et accouchement";
            case 'P' -> "Période périnatale";
            case 'Q' -> "Malformations congénitales";
            case 'R' -> "Symptômes et signes";
            case 'S', 'T' -> "Traumatismes et intoxications";
            case 'V', 'W', 'X', 'Y' -> "Causes externes";
            case 'Z' -> "Recours aux services de santé";
            default -> "Autre";
        };
    }
}
