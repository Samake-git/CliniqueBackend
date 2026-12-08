package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.CategorieAnalyse;
import Gestion.Clinique.Samake.Model.ReferenceLaboratoire;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.Repository.CategorieAnalyseRepository;
import Gestion.Clinique.Samake.Repository.TypeAnalyseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.util.*;

/**
 * Ce que le laborantin n’a pas à saisir lui-même : catégories d’analyse tirées des disciplines connues et dictionnaire
 * des paramètres (unité, type de résultat, valeurs possibles, norme générale) issu du catalogue de référence.
 */
@Service
@Transactional(readOnly = true)
public class AideLaboratoire {
    /** Unités usuelles du laboratoire, proposées en plus de celles du catalogue. */
    static final List<String> UNITES_USUELLES = List.of("g/L", "g/dL", "mg/L", "mg/dL", "mmol/L", "µmol/L", "UI/L", "U/L", "mUI/L",
            "µUI/mL", "ng/mL", "pg/mL", "G/L", "T/L", "%", "fL", "pg", "s", "mm/h", "/µL", "/champ", "mL/min/1,73 m²");
    private static final String DESCRIPTION = "Catégorie usuelle, créée automatiquement à partir des disciplines du laboratoire.";

    private final CategorieAnalyseRepository categories;
    private final TypeAnalyseRepository types;
    private final CatalogueLaboratoire catalogue;

    public AideLaboratoire(CategorieAnalyseRepository categories, TypeAnalyseRepository types, CatalogueLaboratoire catalogue) {
        this.categories = categories;
        this.types = types;
        this.catalogue = catalogue;
    }

    /** Catégorie correspondant à une discipline, créée si la structure ne l’a pas encore. */
    @Transactional
    public CategorieAnalyse categorie(String discipline) {
        if (discipline == null || discipline.isBlank()) return null;
        String nom = discipline.strip();
        return categories.findFirstByNomIgnoreCase(nom).orElseGet(() -> {
            CategorieAnalyse categorie = new CategorieAnalyse();
            categorie.setNom(nom);
            categorie.setDescription(DESCRIPTION);
            return categories.save(categorie);
        });
    }

    /** Complète les catégories avec les disciplines usuelles et celles des examens de la structure, puis les liste. */
    @Transactional
    public List<CategorieAnalyse> categoriesUsuelles() {
        Set<String> disciplines = new LinkedHashSet<>(CatalogueLaboratoire.DISCIPLINES);
        for (TypeAnalyse type : types.findAll()) if (type.getDiscipline() != null && !type.getDiscipline().isBlank()) disciplines.add(type.getDiscipline().strip());
        disciplines.forEach(this::categorie);
        Collator ordre = Collator.getInstance(Locale.FRENCH);
        return categories.findAll().stream().sorted(Comparator.comparing(c -> Objects.toString(c.getNom(), ""), ordre)).toList();
    }

    /** Dictionnaire des paramètres connus, des unités, des disciplines et des natures d’échantillon. */
    public Dictionnaire dictionnaire() {
        Map<String, ParametreConnu> parametres = new TreeMap<>(Collator.getInstance(Locale.FRENCH));
        Set<String> unites = new TreeSet<>(Collator.getInstance(Locale.FRENCH));
        Set<String> echantillons = new TreeSet<>(Collator.getInstance(Locale.FRENCH));
        unites.addAll(UNITES_USUELLES);
        for (CatalogueLaboratoire.Examen examen : catalogue.examens()) {
            if (examen.echantillon() != null) echantillons.add(examen.echantillon());
            Map<String, List<ReferenceLaboratoire>> parParametre = new LinkedHashMap<>();
            for (ReferenceLaboratoire reference : examen.references()) {
                if (reference.calcul() != null) continue;
                if (reference.unite() != null && !reference.unite().isBlank()) unites.add(reference.unite());
                parParametre.computeIfAbsent(reference.parametre().toLowerCase(Locale.ROOT), cle -> new ArrayList<>()).add(reference);
            }
            for (List<ReferenceLaboratoire> liste : parParametre.values()) {
                ReferenceLaboratoire r = liste.getFirst();
                if (parametres.containsKey(r.parametre())) continue;
                ReferenceLaboratoire generale = liste.stream().filter(AideLaboratoire::generale).findFirst().orElse(null);
                if (generale != null) {
                    parametres.put(r.parametre(), new ParametreConnu(r.parametre(), r.code(), r.loinc(), r.unite(), generale.typeReference(),
                            generale.borneBasse(), generale.borneHaute(), generale.critiqueBasse(), generale.critiqueHaute(), generale.attendu(),
                            generale.valeurs(), generale.norme(), generale.decimales(), generale.source(), examen.nom(), examen.discipline(), List.copyOf(liste)));
                } else {
                    // Normes selon l’âge, le sexe ou la grossesse : pas de borne unique, un résumé textuel et la liste complète.
                    parametres.put(r.parametre(), new ParametreConnu(r.parametre(), r.code(), r.loinc(), r.unite(), null, null, null, null, null, null,
                            r.valeurs(), resume(liste), r.decimales(), r.source(), examen.nom(), examen.discipline(), List.copyOf(liste)));
                }
            }
        }
        for (TypeAnalyse type : types.findAll()) if (type.getEchantillon() != null) echantillons.add(type.getEchantillon());
        Set<String> disciplines = new LinkedHashSet<>(CatalogueLaboratoire.DISCIPLINES);
        for (TypeAnalyse type : types.findAll()) if (type.getDiscipline() != null && !type.getDiscipline().isBlank()) disciplines.add(type.getDiscipline().strip());
        return new Dictionnaire(List.copyOf(parametres.values()), List.copyOf(unites), List.copyOf(disciplines), List.copyOf(echantillons));
    }

    private static String resume(List<ReferenceLaboratoire> liste) {
        StringJoiner texte = new StringJoiner(" ; ");
        for (ReferenceLaboratoire r : liste) {
            String valeur = r.typeReference() == ReferenceLaboratoire.TypeReference.QUALITATIVE ? r.attendu()
                    : r.borneBasse() == null ? "≤ " + r.borneHaute() : r.borneHaute() == null ? "≥ " + r.borneBasse() : r.borneBasse() + " à " + r.borneHaute();
            texte.add((r.contexte() == null ? "" : r.contexte() + " : ") + valeur);
        }
        String resultat = texte.toString();
        return resultat.length() <= 255 ? resultat : resultat.substring(0, 254) + "…";
    }

    private static boolean generale(ReferenceLaboratoire r) {
        return r.sexe() == null && r.ageMinJours() == null && r.ageMaxJours() == null && r.grossesse() == null;
    }

    public record ParametreConnu(String parametre, String code, String loinc, String unite, ReferenceLaboratoire.TypeReference typeReference,
                                 String borneBasse, String borneHaute, String critiqueBasse, String critiqueHaute, String attendu,
                                 String valeurs, String norme, Integer decimales, String source, String examen, String discipline,
                                 List<ReferenceLaboratoire> references) {}
    public record Dictionnaire(List<ParametreConnu> parametres, List<String> unites, List<String> disciplines, List<String> echantillons) {}
}
