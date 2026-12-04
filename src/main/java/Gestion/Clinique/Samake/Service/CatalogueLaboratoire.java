package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.ReferenceLaboratoire;
import Gestion.Clinique.Samake.Model.ReferenceLaboratoire.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Catalogue de référence fourni avec Keneyaso (resources/laboratoire/catalogue-reference.json) :
 * examens courants avec codes LOINC, unités, normes par sexe, âge et grossesse, seuils critiques et formules.
 * Chaque structure l’importe puis l’adapte ; les valeurs doivent être validées par son biologiste.
 */
@Component
public class CatalogueLaboratoire {
    public static final List<String> DISCIPLINES = List.of("Hématologie", "Hémostase", "Biochimie", "Hormonologie",
            "Immunologie et sérologie", "Parasitologie", "Urines");

    private final String version;
    private final Map<String, Examen> examens = new LinkedHashMap<>();
    private final List<Bilan> bilans = new ArrayList<>();

    public CatalogueLaboratoire() {
        var lecteur = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        try (InputStream flux = new ClassPathResource("laboratoire/catalogue-reference.json").getInputStream()) {
            Fichier fichier = lecteur.readValue(flux, Fichier.class);
            version = fichier.version();
            for (ExamenJson examen : fichier.examens()) {
                List<ReferenceLaboratoire> references = new ArrayList<>();
                List<String> parametres = new ArrayList<>();
                for (ParametreJson parametre : examen.parametres()) {
                    parametres.add(parametre.nom());
                    TypeReference type = switch (parametre.type()) {
                        case "QUANTITATIVE" -> TypeReference.QUANTITATIVE;
                        case "QUALITATIVE" -> TypeReference.QUALITATIVE;
                        default -> null;
                    };
                    for (NormeJson norme : parametre.normes()) {
                        references.add(new ReferenceLaboratoire(parametre.nom(), parametre.unite(), parametre.norme(),
                                norme.contexte(), type, norme.borneBasse(), norme.borneHaute(), norme.critiqueBasse(),
                                norme.critiqueHaute(), parametre.attendu(), type == null ? null : norme.source(),
                                parametre.code(), parametre.loinc(), norme.sexe(), norme.ageMinJours(), norme.ageMaxJours(),
                                norme.grossesse(), parametre.valeurs(), parametre.calcul(), parametre.decimales(), parametre.delta()));
                    }
                }
                examens.put(examen.code(), new Examen(examen.code(), examen.nom(), examen.discipline(), examen.echantillon(),
                        examen.loinc(), List.copyOf(parametres), List.copyOf(references), examen.delaiRoutine(), examen.delaiUrgence()));
            }
            for (Bilan bilan : fichier.bilans() == null ? List.<Bilan>of() : fichier.bilans()) {
                if (!examens.keySet().containsAll(bilan.examens())) throw new IllegalStateException("Bilan incohérent : " + bilan.code());
                bilans.add(new Bilan(bilan.code(), bilan.nom(), List.copyOf(bilan.examens())));
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Catalogue de laboratoire illisible", exception);
        }
    }

    public String version() { return version; }

    public List<Examen> examens() { return List.copyOf(examens.values()); }

    public List<Bilan> bilans() { return List.copyOf(bilans); }

    public Optional<Bilan> bilan(String code) { return bilans.stream().filter(b -> b.code().equals(code)).findFirst(); }

    public Optional<Examen> examen(String code) { return Optional.ofNullable(code == null ? null : examens.get(code)); }

    public static int ordreDiscipline(String discipline) {
        int position = DISCIPLINES.indexOf(discipline);
        return position < 0 ? DISCIPLINES.size() : position;
    }

    public record Examen(String code, String nom, String discipline, String echantillon, String loinc,
                         List<String> parametres, List<ReferenceLaboratoire> references, Integer delaiRoutine, Integer delaiUrgence) {}

    /** Bilan proposé : codes d’examens du catalogue prescrits ensemble. */
    public record Bilan(String code, String nom, List<String> examens) {}

    record Fichier(String version, String source, List<ExamenJson> examens, List<Bilan> bilans) {}
    record ExamenJson(String code, String nom, String discipline, String echantillon, String loinc, List<ParametreJson> parametres,
                      Integer delaiRoutine, Integer delaiUrgence) {}
    record ParametreJson(String code, String nom, String loinc, String unite, String type, Integer decimales, String delta,
                         String calcul, String valeurs, String attendu, String norme, List<NormeJson> normes) {}
    record NormeJson(String contexte, String sexe, Integer ageMinJours, Integer ageMaxJours, Boolean grossesse,
                     String borneBasse, String borneHaute, String critiqueBasse, String critiqueHaute, String source) {}
}
