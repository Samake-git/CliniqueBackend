package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bilan kinésithérapique (initial, intermédiaire ou final) : mesures des échelles validées (référentiel commun), cotation
 * du fonctionnement selon la CIF de l'OMS et diagnostic kinésithérapique. Les mesures sont comparables d'un bilan à l'autre.
 */
@Entity
@Table(name = "bilan_reeducation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BilanReeducation extends StructureEntity {

    public enum Type { INITIAL, INTERMEDIAIRE, FINAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "programme_id", nullable = false)
    private ProgrammeReeducation programme;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;
    @Column(nullable = false)
    private Instant faitLe;
    private Long auteurId;
    @Column(length = 120)
    private String auteurNom;
    /** Échelle visuelle analogique de la douleur, de 0 à 10. */
    private Integer douleur;
    /** Amplitude articulaire mesurée, en degrés. */
    private Integer amplitude;
    /** Force musculaire, cotation MRC de 0 à 5. */
    @Column(name = "force_musculaire")
    private Integer force;
    /** Score d'autonomie de 0 (dépendant) à 100 (autonome), type indice de Barthel. */
    private Integer autonomie;
    /** Périmètre de marche, en mètres. */
    private Integer perimetreMarche;
    @Column(length = 200)
    private String testFonctionnel;
    @Column(length = 1000)
    private String commentaire;
    /** Diagnostic kinésithérapique : déficiences, limitations d'activité et restrictions de participation retenues. */
    @Column(length = 2000)
    private String synthese;
    /** Ce que le patient attend de la rééducation, dans ses mots (attentes, projet de vie). */
    @Column(length = 500)
    private String attentesPatient;
    @ElementCollection
    @CollectionTable(name = "bilan_reeducation_mesure", joinColumns = @JoinColumn(name = "bilan_id"))
    @MapKeyColumn(name = "code", length = 60)
    @Column(name = "valeur", nullable = false)
    private Map<String, Double> mesures = new LinkedHashMap<>();
    @ElementCollection
    @CollectionTable(name = "bilan_reeducation_cif", joinColumns = @JoinColumn(name = "bilan_id"))
    @OrderColumn(name = "rang")
    private List<CotationCif> cotations = new ArrayList<>();
    private Instant modifieLe;

    /** Cotation d'une catégorie CIF : qualificatif 0 à 4 (8 non précisé, 9 sans objet) ; facteur environnemental facilitateur ou obstacle. */
    @Embeddable
    public record CotationCif(@Column(name = "code", length = 10, nullable = false) String code,
                              @Column(name = "qualificatif", nullable = false) int qualificatif,
                              @Column(name = "facilitateur") Boolean facilitateur,
                              @Column(name = "note", length = 200) String note) {}

    public BilanReeducation(ProgrammeReeducation programme, Type type, Long auteurId, String auteurNom, Integer douleur, Integer amplitude,
                            Integer force, Integer autonomie, Integer perimetreMarche, String testFonctionnel, String commentaire) {
        this.programme = programme;
        this.type = type;
        this.faitLe = Instant.now();
        this.auteurId = auteurId;
        this.auteurNom = auteurNom;
        this.douleur = douleur;
        this.amplitude = amplitude;
        this.force = force;
        this.autonomie = autonomie;
        this.perimetreMarche = perimetreMarche;
        this.testFonctionnel = testFonctionnel;
        this.commentaire = commentaire;
    }

    BilanReeducation(ProgrammeReeducation programme, Type type, Long auteurId, String auteurNom) {
        this.programme = programme;
        this.type = type;
        this.faitLe = Instant.now();
        this.auteurId = auteurId;
        this.auteurNom = auteurNom;
    }

    /** Remplace le contenu du bilan ; les anciennes colonnes (douleur, force, autonomie…) restent remplies pour les écrans et exports existants. */
    void renseigner(Map<String, Double> mesures, List<CotationCif> cotations, Integer douleur, Integer amplitude, Integer force, Integer autonomie,
                    Integer perimetreMarche, String testFonctionnel, String commentaire, String synthese, String attentesPatient, boolean modification) {
        this.mesures.clear();
        this.mesures.putAll(mesures);
        this.cotations.clear();
        this.cotations.addAll(cotations);
        this.douleur = douleur;
        this.amplitude = amplitude;
        this.force = force;
        this.autonomie = autonomie;
        this.perimetreMarche = perimetreMarche;
        this.testFonctionnel = testFonctionnel;
        this.commentaire = commentaire;
        this.synthese = synthese;
        this.attentesPatient = attentesPatient;
        if (modification) this.modifieLe = Instant.now();
    }
}
