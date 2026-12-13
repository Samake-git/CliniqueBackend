package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Reeducation.ReferentielReeducation.CategorieCif;
import Gestion.Clinique.Samake.Reeducation.ReferentielReeducation.Groupe;
import Gestion.Clinique.Samake.Reeducation.ReferentielReeducation.Mesure;
import Gestion.Clinique.Samake.Reeducation.ReferentielReeducation.Sens;

import java.time.Instant;
import java.util.*;

/**
 * Comparaison automatique des bilans d'un programme : pour chaque mesure, la valeur de départ, la dernière, l'écart et s'il
 * s'agit d'un progrès (selon le sens de la mesure) ; pour chaque catégorie CIF, le qualificatif de départ et l'actuel ;
 * pour les objectifs, le taux d'atteinte et le score T de la GAS.
 */
public final class EvolutionReeducation {

    private EvolutionReeducation() {}

    public enum Tendance { PROGRES, STABLE, RECUL, UNIQUE }

    public record Point(Long bilanId, BilanReeducation.Type type, Instant date, double valeur) {}

    public record LigneMesure(String code, String libelle, Groupe groupe, String groupeLibelle, String unite, Sens sens, Double normale,
                              Double initiale, Double actuelle, Double ecart, Tendance tendance, Integer pourcentNormale, boolean aRisque,
                              String lecture, List<Point> points) {}

    public record LigneCif(String code, String libelle, String composante, boolean readaptation, Integer initial, Integer actuel,
                           Boolean facilitateur, Tendance tendance) {}

    public record Objectifs(int total, int evalues, int atteints, int partiels, int nonAtteints, Integer tauxAtteinte, Integer scoreT) {}

    public record Evolution(List<LigneMesure> mesures, List<LigneCif> cif, Objectifs objectifs, Integer barthelInitial, Integer barthelActuel,
                            Integer douleurInitiale, Integer douleurActuelle, int progres, int reculs) {}

    public static Evolution calculer(List<BilanReeducation> bilans, List<ObjectifReeducation> objectifs) {
        List<BilanReeducation> ordre = bilans.stream()
                .sorted(Comparator.comparing(BilanReeducation::getFaitLe).thenComparing(BilanReeducation::getId)).toList();

        // Mesures : dans l'ordre du référentiel, puis l'indice de Barthel total.
        Map<String, List<Point>> parCode = new LinkedHashMap<>();
        for (Mesure m : ReferentielReeducation.MESURES) parCode.put(m.code(), new ArrayList<>());
        List<Point> barthel = new ArrayList<>();
        for (BilanReeducation b : ordre) {
            b.getMesures().forEach((code, valeur) -> {
                List<Point> points = parCode.get(code);
                if (points != null) points.add(new Point(b.getId(), b.getType(), b.getFaitLe(), valeur));
            });
            Integer total = ReferentielReeducation.barthel(b.getMesures());
            if (total == null && b.getMesures().isEmpty() && b.getAutonomie() != null) total = b.getAutonomie();
            if (total != null) barthel.add(new Point(b.getId(), b.getType(), b.getFaitLe(), total));
            // Bilans saisis avant le référentiel : la douleur et le périmètre étaient des colonnes simples.
            if (b.getMesures().isEmpty()) {
                if (b.getDouleur() != null) parCode.get("EVA").add(new Point(b.getId(), b.getType(), b.getFaitLe(), b.getDouleur()));
                if (b.getPerimetreMarche() != null) parCode.get("PERIMETRE").add(new Point(b.getId(), b.getType(), b.getFaitLe(), b.getPerimetreMarche()));
            }
        }
        List<LigneMesure> lignes = new ArrayList<>();
        int progres = 0, reculs = 0;
        if (!barthel.isEmpty()) {
            Mesure indice = new Mesure("BARTHEL", "Indice de Barthel (total)", Groupe.AUTONOMIE, "/100", 0, 100, Sens.HAUSSE, 100d, 60d,
                    "Somme des 10 items.", List.of());
            LigneMesure ligne = ligne(indice, barthel);
            lignes.add(ligne);
            if (ligne.tendance() == Tendance.PROGRES) progres++;
            if (ligne.tendance() == Tendance.RECUL) reculs++;
        }
        for (Mesure m : ReferentielReeducation.MESURES) {
            List<Point> points = parCode.get(m.code());
            if (points.isEmpty() || m.code().startsWith("BARTHEL.")) continue;
            LigneMesure ligne = ligne(m, points);
            lignes.add(ligne);
            if (ligne.tendance() == Tendance.PROGRES) progres++;
            if (ligne.tendance() == Tendance.RECUL) reculs++;
        }

        // Profil CIF : premier et dernier qualificatif chiffré (0 à 4) de chaque catégorie cotée.
        Map<String, Integer> initiaux = new LinkedHashMap<>();
        Map<String, Integer> actuels = new LinkedHashMap<>();
        Map<String, Boolean> facilitateurs = new HashMap<>();
        for (BilanReeducation b : ordre) {
            for (BilanReeducation.CotationCif c : b.getCotations()) {
                if (c.qualificatif() > 4) continue;
                initiaux.putIfAbsent(c.code(), c.qualificatif());
                actuels.put(c.code(), c.qualificatif());
                if (c.facilitateur() != null) facilitateurs.put(c.code(), c.facilitateur());
            }
        }
        List<LigneCif> cif = new ArrayList<>();
        for (CategorieCif categorie : ReferentielReeducation.CIF) {
            Integer initial = initiaux.get(categorie.code());
            if (initial == null) continue;
            Integer actuel = actuels.get(categorie.code());
            boolean multiple = ordre.stream().filter(b -> b.getCotations().stream()
                    .anyMatch(c -> c.code().equals(categorie.code()) && c.qualificatif() <= 4)).count() > 1;
            Boolean facilitateur = facilitateurs.get(categorie.code());
            Tendance tendance;
            if (!multiple) tendance = Tendance.UNIQUE;
            else if (Boolean.TRUE.equals(facilitateur)) tendance = actuel > initial ? Tendance.PROGRES : actuel < initial ? Tendance.RECUL : Tendance.STABLE;
            else tendance = actuel < initial ? Tendance.PROGRES : actuel > initial ? Tendance.RECUL : Tendance.STABLE;
            cif.add(new LigneCif(categorie.code(), categorie.libelle(), categorie.composante().libelle, categorie.readaptation(), initial, actuel,
                    facilitateur, tendance));
        }

        // Objectifs (GAS).
        List<ObjectifReeducation> suivis = objectifs.stream().filter(o -> o.getStatut() != ObjectifReeducation.Statut.ABANDONNE).toList();
        List<Integer> scores = suivis.stream().map(ObjectifReeducation::getGas).filter(Objects::nonNull).toList();
        int atteints = (int) suivis.stream().filter(o -> o.getStatut() == ObjectifReeducation.Statut.ATTEINT).count();
        int partiels = (int) suivis.stream().filter(o -> o.getStatut() == ObjectifReeducation.Statut.PARTIELLEMENT_ATTEINT).count();
        int non = (int) suivis.stream().filter(o -> o.getStatut() == ObjectifReeducation.Statut.NON_ATTEINT).count();
        int evalues = atteints + partiels + non;
        Objectifs bilanObjectifs = new Objectifs(suivis.size(), evalues, atteints, partiels, non,
                evalues == 0 ? null : Math.round(100f * atteints / evalues), ReferentielReeducation.scoreT(scores));

        LigneMesure eva = lignes.stream().filter(l -> l.code().equals("EVA")).findFirst().orElse(null);
        LigneMesure indice = lignes.stream().filter(l -> l.code().equals("BARTHEL")).findFirst().orElse(null);
        return new Evolution(lignes, cif, bilanObjectifs,
                indice == null ? null : indice.initiale().intValue(), indice == null ? null : indice.actuelle().intValue(),
                eva == null ? null : eva.initiale().intValue(), eva == null ? null : eva.actuelle().intValue(), progres, reculs);
    }

    private static LigneMesure ligne(Mesure m, List<Point> points) {
        double initiale = points.get(0).valeur();
        double actuelle = points.get(points.size() - 1).valeur();
        double ecart = actuelle - initiale;
        Tendance tendance;
        if (points.size() < 2) tendance = Tendance.UNIQUE;
        else if (Math.abs(ecart) < 1e-9) tendance = Tendance.STABLE;
        else tendance = (ecart > 0) == (m.sens() == Sens.HAUSSE) ? Tendance.PROGRES : Tendance.RECUL;
        Integer pourcent = m.normale() != null && m.normale() > 0 && m.sens() == Sens.HAUSSE
                ? (int) Math.round(100 * actuelle / m.normale()) : null;
        String lecture = null;
        if (m.code().equals("BARTHEL")) lecture = ReferentielReeducation.lectureBarthel((int) actuelle);
        else if (!m.choix().isEmpty()) {
            lecture = m.choix().stream().filter(c -> c.valeur() == actuelle).map(ReferentielReeducation.Choix::libelle).findFirst().orElse(null);
        }
        return new LigneMesure(m.code(), m.libelle(), m.groupe(), m.groupe().libelle, m.unite(), m.sens(), m.normale(), initiale, actuelle, ecart,
                tendance, pourcent, ReferentielReeducation.aRisque(m, actuelle), lecture, List.copyOf(points));
    }
}
