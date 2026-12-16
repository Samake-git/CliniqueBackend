package Gestion.Clinique.Samake.Assistant;

import java.util.List;
import java.util.Map;

/**
 * Transforme un texte en vecteur creux normalisé (norme 1). L'implémentation par défaut,
 * {@link EncodeurHache}, tient en quelques centaines de kilo-octets et ne charge aucun modèle.
 * Un encodeur ONNX (petit modèle d'embeddings multilingue) peut la remplacer en déclarant un autre bean
 * {@code EncodeurTexte} : le classifieur n'en dépend que par cette interface.
 */
public interface EncodeurTexte {

    /** Prépare l'encodeur sur le corpus d'exemples (pondérations IDF, vocabulaire…). */
    default void apprendre(List<String> corpus) {}

    Map<Integer, Float> encoder(String texte);

    static double cosinus(Map<Integer, Float> a, Map<Integer, Float> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        Map<Integer, Float> petit = a.size() <= b.size() ? a : b, grand = petit == a ? b : a;
        double somme = 0;
        for (var e : petit.entrySet()) {
            Float v = grand.get(e.getKey());
            if (v != null) somme += e.getValue() * v;
        }
        return Math.max(0, Math.min(1, somme));
    }
}
