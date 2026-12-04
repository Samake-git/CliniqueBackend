package Gestion.Clinique.Samake.Service;

import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Évalue les formules des paramètres calculés (VGM, LDL, DFG…).
 * Grammaire : nombres, codes de paramètres (HB, CREA…), AGE (années), FEMME (1 ou 0),
 * + - * / , parenthèses et fonctions pow(a, b), min(a, b), max(a, b).
 */
public final class FormuleLaboratoire {
    private final String texte;
    private final Function<String, Double> variables;
    private int position;

    private FormuleLaboratoire(String texte, Function<String, Double> variables) {
        this.texte = texte;
        this.variables = variables;
    }

    /** Variable absente : le paramètre calculé ne peut pas encore être produit. */
    public static final class VariableManquante extends RuntimeException {
        VariableManquante(String nom) { super(nom, null, false, false); }
    }

    public static Double evaluer(String formule, Map<String, Double> valeurs) {
        try {
            double resultat = new FormuleLaboratoire(formule, nom -> {
                Double valeur = valeurs.get(nom);
                if (valeur == null) throw new VariableManquante(nom);
                return valeur;
            }).analyser();
            return Double.isFinite(resultat) ? resultat : null;
        } catch (VariableManquante manquante) {
            return null;
        }
    }

    /** Vérifie la syntaxe ; renvoie un message d’erreur ou null. */
    public static String erreurSyntaxe(String formule) {
        try {
            new FormuleLaboratoire(formule, nom -> 1.0).analyser();
            return null;
        } catch (IllegalArgumentException exception) {
            return exception.getMessage();
        }
    }

    private double analyser() {
        double valeur = somme();
        espaces();
        if (position < texte.length()) throw new IllegalArgumentException("Caractère inattendu dans la formule : « " + texte.charAt(position) + " ».");
        return valeur;
    }

    private double somme() {
        double valeur = produit();
        while (true) {
            if (accepter('+')) valeur += produit();
            else if (accepter('-')) valeur -= produit();
            else return valeur;
        }
    }

    private double produit() {
        double valeur = facteur();
        while (true) {
            if (accepter('*')) valeur *= facteur();
            else if (accepter('/')) valeur /= facteur();
            else return valeur;
        }
    }

    private double facteur() {
        if (accepter('-')) return -facteur();
        if (accepter('+')) return facteur();
        if (accepter('(')) {
            double valeur = somme();
            attendre(')');
            return valeur;
        }
        espaces();
        int debut = position;
        if (position < texte.length() && (Character.isDigit(texte.charAt(position)) || texte.charAt(position) == '.')) {
            while (position < texte.length() && (Character.isDigit(texte.charAt(position)) || texte.charAt(position) == '.')) position++;
            try {
                return Double.parseDouble(texte.substring(debut, position));
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("Nombre invalide dans la formule.");
            }
        }
        while (position < texte.length() && (Character.isLetterOrDigit(texte.charAt(position)) || texte.charAt(position) == '_')) position++;
        if (debut == position) throw new IllegalArgumentException("Formule incomplète.");
        String nom = texte.substring(debut, position).toUpperCase(Locale.ROOT);
        if (accepter('(')) {
            double a = somme();
            double b = 0;
            if (!nom.equals("ABS")) {
                attendre(',');
                b = somme();
            }
            attendre(')');
            return switch (nom) {
                case "POW" -> Math.pow(a, b);
                case "MIN" -> Math.min(a, b);
                case "MAX" -> Math.max(a, b);
                case "ABS" -> Math.abs(a);
                default -> throw new IllegalArgumentException("Fonction inconnue dans la formule : " + nom + ".");
            };
        }
        return variables.apply(nom);
    }

    private boolean accepter(char caractere) {
        espaces();
        if (position < texte.length() && texte.charAt(position) == caractere) {
            position++;
            return true;
        }
        return false;
    }

    private void attendre(char caractere) {
        if (!accepter(caractere)) throw new IllegalArgumentException("« " + caractere + " » attendu dans la formule.");
    }

    private void espaces() {
        while (position < texte.length() && Character.isWhitespace(texte.charAt(position))) position++;
    }
}
