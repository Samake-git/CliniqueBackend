package Gestion.Clinique.Samake.Assistant;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Similarité sémantique légère : sac de mots racinisés, paires de mots voisins et trigrammes de caractères
 * (pour tolérer les fautes de frappe : « consultaion », « despense »), pondérés par IDF et projetés par hachage
 * dans 2^18 dimensions. Mémoire : quelques Ko par exemple ; coût : O(longueur du texte).
 */
public class EncodeurHache implements EncodeurTexte {
    private static final int DIMENSIONS = 1 << 18;
    private static final float POIDS_MOT = 1.0f, POIDS_PAIRE = 0.7f, POIDS_TRIGRAMME = 0.35f;

    private final Map<Integer, Float> idf = new HashMap<>();
    private float idfParDefaut = 1f;

    @Override
    public synchronized void apprendre(List<String> corpus) {
        Map<Integer, Integer> documents = new HashMap<>();
        for (String texte : corpus) {
            Set<Integer> vus = new HashSet<>(traits(texte).keySet());
            vus.forEach(t -> documents.merge(t, 1, Integer::sum));
        }
        int n = Math.max(1, corpus.size());
        idf.clear();
        documents.forEach((t, df) -> idf.put(t, (float) (Math.log((n + 1.0) / (df + 1.0)) + 1.0)));
        idfParDefaut = (float) (Math.log(n + 1.0) + 1.0);
    }

    @Override
    public Map<Integer, Float> encoder(String texte) {
        Map<Integer, Float> vecteur = traits(texte);
        double norme = 0;
        for (var e : vecteur.entrySet()) {
            float v = e.getValue() * idf.getOrDefault(e.getKey(), idfParDefaut);
            e.setValue(v);
            norme += v * v;
        }
        if (norme == 0) return vecteur;
        float inverse = (float) (1 / Math.sqrt(norme));
        vecteur.replaceAll((k, v) -> v * inverse);
        return vecteur;
    }

    private static Map<Integer, Float> traits(String texte) {
        List<String> mots = TexteNormalise.mots(texte);
        Map<Integer, Float> traits = new HashMap<>();
        for (int i = 0; i < mots.size(); i++) {
            String mot = mots.get(i);
            ajouter(traits, "m:" + mot, POIDS_MOT);
            if (i > 0) ajouter(traits, "p:" + mots.get(i - 1) + "_" + mot, POIDS_PAIRE);
            String borne = "<" + mot + ">";
            for (int j = 0; j + 3 <= borne.length(); j++) ajouter(traits, "t:" + borne.substring(j, j + 3), POIDS_TRIGRAMME);
        }
        return traits;
    }

    private static void ajouter(Map<Integer, Float> traits, String trait, float poids) {
        traits.merge(Math.floorMod(trait.hashCode() * 0x9E3779B1, DIMENSIONS), poids, Float::sum);
    }
}
