package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Caisse.CaisseCentraleService.Detail;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ce que le patient doit payer maintenant, élément par élément : ce qu'un reçu précédent a déjà réglé n'y est plus. Les
 * paiements passés couvrent d'abord ce qui figurait sur les reçus d'avant (la consultation du matin, les premières nuits),
 * puis le reste dans l'ordre de la facture : l'analyse ajoutée ensuite apparaît donc seule.
 */
final class ElementsAPayer {
    private ElementsAPayer() {}

    /** Pour chaque élément, la part qui n'est pas encore réglée ; {@code avant} : détails des reçus précédents, du plus ancien au plus récent. */
    static long[] restes(List<Detail> elements, List<List<Detail>> avant, long partAssureur, long dejaPaye) {
        long[] restes = elements.stream().mapToLong(Detail::montant).toArray();
        long total = 0;
        for (long r : restes) total += r;
        long patient = Math.max(0, total - partAssureur);
        if (dejaPaye <= 0 || total <= 0) return restes;
        // Avec une assurance, 1 000 FCFA versés par le patient règlent plus de 1 000 FCFA d'actes.
        long couvert = dejaPaye >= patient ? total : partAssureur <= 0 ? dejaPaye
                : BigDecimal.valueOf(dejaPaye).multiply(BigDecimal.valueOf(total)).divide(BigDecimal.valueOf(patient), 0, RoundingMode.FLOOR).longValueExact();
        long[] ranges = new long[restes.length];
        for (List<Detail> ancien : avant) {
            Map<String, Long> alors = new HashMap<>();
            for (Detail d : ancien) alors.merge(cle(d), d.montant(), Long::sum);
            for (int i = 0; i < restes.length; i++) {
                Detail d = elements.get(i);
                long present = Math.min(alors.getOrDefault(cle(d), 0L), d.montant());
                if (present <= 0) continue;
                alors.merge(cle(d), -present, Long::sum);
                couvert = couvrir(restes, ranges, i, present, couvert);
            }
        }
        for (int i = 0; i < restes.length; i++) couvert = couvrir(restes, ranges, i, elements.get(i).montant(), couvert);
        return restes;
    }

    private static long couvrir(long[] restes, long[] ranges, int i, long jusqua, long couvert) {
        long tranche = jusqua - ranges[i];
        if (tranche <= 0) return couvert;
        long pris = Math.min(tranche, couvert);
        restes[i] -= pris;
        ranges[i] += tranche;
        return couvert - pris;
    }

    /** Éléments à montrer au patient : ceux qui sont réglés disparaissent, une quantité entamée est réduite à ce qui reste. */
    static List<Detail> visibles(List<Detail> elements, long[] restes) {
        List<Detail> visibles = new ArrayList<>();
        for (int i = 0; i < restes.length; i++) {
            Detail d = elements.get(i);
            long reste = restes[i];
            if (reste <= 0) continue;
            if (reste == d.montant()) visibles.add(d);
            else if (d.quantite() != null && d.prixUnitaire() != null && d.prixUnitaire() > 0 && reste % d.prixUnitaire() == 0) {
                visibles.add(new Detail(d.libelle(), (int) (reste / d.prixUnitaire()), d.prixUnitaire(), reste));
            } else visibles.add(new Detail(d.libelle() + " (solde)", null, null, reste));
        }
        return visibles;
    }

    private static String cle(Detail d) {
        String libelle = d.libelle() == null ? "" : d.libelle();
        return (libelle.length() > 200 ? libelle.substring(0, 200) : libelle) + "|" + d.prixUnitaire();
    }
}
