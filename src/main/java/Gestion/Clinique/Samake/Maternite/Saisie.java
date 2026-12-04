package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.Utilisateur;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Contrôles de saisie communs au module maternité : bornes cliniques, textes et messages d'erreur. */
final class Saisie {
    private Saisie() { }

    static Integer entier(BigDecimal valeur, int min, int max, String message) {
        if (valeur == null) return null;
        try {
            int nombre = valeur.intValueExact();
            if (nombre < min || nombre > max) throw new ArithmeticException();
            return nombre;
        } catch (ArithmeticException e) {
            throw erreur(HttpStatus.BAD_REQUEST, message);
        }
    }

    static int entierRequis(BigDecimal valeur, int min, int max, String message) {
        Integer nombre = entier(valeur, min, max, message);
        if (nombre == null) throw erreur(HttpStatus.BAD_REQUEST, message);
        return nombre;
    }

    static Double decimal(BigDecimal valeur, double min, double max, String message) {
        if (valeur == null) return null;
        double nombre = valeur.setScale(1, RoundingMode.HALF_UP).doubleValue();
        if (nombre < min || nombre > max) throw erreur(HttpStatus.BAD_REQUEST, message);
        return nombre;
    }

    static String texte(String valeur, int maximum, String message) {
        String texte = optionnel(valeur, maximum);
        if (texte == null) throw erreur(HttpStatus.BAD_REQUEST, message);
        return texte;
    }

    static String optionnel(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank()) return null;
        String texte = valeur.trim();
        if (texte.length() > maximum) throw erreur(HttpStatus.BAD_REQUEST, "Texte trop long : " + maximum + " caractères au maximum.");
        return texte;
    }

    static <E extends Enum<E>> E requis(E valeur, String message) {
        if (valeur == null) throw erreur(HttpStatus.BAD_REQUEST, message);
        return valeur;
    }

    static String nom(Utilisateur utilisateur) {
        if (utilisateur == null) return null;
        String nom = Stream.of(utilisateur.getPrenom(), utilisateur.getNom()).filter(Objects::nonNull).collect(Collectors.joining(" ")).trim();
        return nom.length() > 120 ? nom.substring(0, 120) : nom;
    }

    static ResponseStatusException erreur(HttpStatus code, String message) { return new ResponseStatusException(code, message); }
}
