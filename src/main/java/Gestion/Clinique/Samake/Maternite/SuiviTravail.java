package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Une colonne du partographe GGTA (guide de gestion du travail d'accouchement, OMS 2020) : soins de soutien, bébé, femme, progression
 * du travail, médicaments et décision partagée, relevés à une heure donnée de la phase active ou du deuxième stade.
 */
@Entity
@Table(name = "suivi_travail", indexes = @Index(name = "idx_suivi_travail_grossesse", columnList = "tenant_id, grossesse_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SuiviTravail extends StructureEntity {
    public enum Posture { MOBILE, DECUBITUS_DORSAL, AUTRE }
    public enum Ralentissement { AUCUN, PRECOCE, TARDIF, VARIABLE }
    /** Liquide amniotique noté au partographe : I intact, C clair, M+ à M+++ méconial, S sanglant. */
    public enum LiquideTravail { INTACT, CLAIR, MECONIAL_1, MECONIAL_2, MECONIAL_3, SANGLANT }
    /** Position de la tête : A antérieure (normale), P postérieure, T transverse. */
    public enum Position { ANTERIEURE, POSTERIEURE, TRANSVERSE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    @Column(nullable = false)
    private Instant faiteLe;
    private boolean deuxiemeStade;
    // Soins de soutien
    private Boolean accompagnant;
    private Boolean antiDouleur;
    private Boolean liquidesOraux;
    @Enumerated(EnumType.STRING)
    @Column(length = 18)
    private Posture posture;
    // Bébé
    private Integer rcfBase;
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Ralentissement ralentissement;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private LiquideTravail liquide;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Position position;
    private Integer bosse;
    private Integer modelage;
    // Femme
    private Integer pouls;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private Double temperature;
    private Integer proteinurie;
    private Integer acetonurie;
    // Progression du travail
    private Integer contractions;
    private Integer dureeContractions;
    private Integer dilatation;
    private Integer descente;
    // Médicaments
    @Column(length = 60)
    private String ocytocine;
    @Column(length = 300)
    private String medicaments;
    @Column(length = 300)
    private String liquidesIv;
    // Décision partagée
    @Column(length = 600)
    private String evaluation;
    @Column(length = 600)
    private String planSoins;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    private Instant creeLe;

    SuiviTravail(Grossesse grossesse, Long auteur, String auteurNom) {
        this.grossesse = grossesse;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    void soutien(Instant faiteLe, boolean deuxiemeStade, Boolean accompagnant, Boolean antiDouleur, Boolean liquidesOraux, Posture posture) {
        this.faiteLe = faiteLe;
        this.deuxiemeStade = deuxiemeStade;
        this.accompagnant = accompagnant;
        this.antiDouleur = antiDouleur;
        this.liquidesOraux = liquidesOraux;
        this.posture = posture;
    }

    void bebe(Integer rcf, Ralentissement ralentissement, LiquideTravail liquide, Position position, Integer bosse, Integer modelage) {
        this.rcfBase = rcf;
        this.ralentissement = ralentissement;
        this.liquide = liquide;
        this.position = position;
        this.bosse = bosse;
        this.modelage = modelage;
    }

    void femme(Integer pouls, Integer systolique, Integer diastolique, Double temperature, Integer proteinurie, Integer acetonurie) {
        this.pouls = pouls;
        this.tensionSystolique = systolique;
        this.tensionDiastolique = diastolique;
        this.temperature = temperature;
        this.proteinurie = proteinurie;
        this.acetonurie = acetonurie;
    }

    void progression(Integer contractions, Integer duree, Integer dilatation, Integer descente) {
        this.contractions = contractions;
        this.dureeContractions = duree;
        this.dilatation = dilatation;
        this.descente = descente;
    }

    void traitements(String ocytocine, String medicaments, String liquidesIv, String evaluation, String planSoins) {
        this.ocytocine = ocytocine;
        this.medicaments = medicaments;
        this.liquidesIv = liquidesIv;
        this.evaluation = evaluation;
        this.planSoins = planSoins;
    }
}
