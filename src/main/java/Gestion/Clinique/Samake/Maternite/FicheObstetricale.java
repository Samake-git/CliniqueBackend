package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.StructureEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Dossier obstétrical d'une grossesse, sur le modèle de la fiche papier des centres de santé de référence du Mali :
 * admission (salle, lit, référence), identité complète de la femme et du procréateur, antécédents, examen de la grossesse actuelle,
 * examen à l'entrée en salle de travail (dont le bassin), marche du travail, délivrance et examen du délivre, intervention.
 * Il complète, sans les remplacer, la grossesse, l'admission, le partographe et l'accouchement déjà saisis.
 * Chaque partie se remplit à son moment : rien n'est obligatoire tant que l'étape n'est pas validée.
 */
@Entity
@Table(name = "fiche_obstetricale",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_fiche_obstetricale_grossesse", columnNames = {"tenant_id", "grossesse_id"}),
                @UniqueConstraint(name = "uk_fiche_obstetricale_numero", columnNames = {"tenant_id", "numero"})},
        indexes = @Index(name = "idx_fiche_obstetricale_entree", columnList = "tenant_id, entree_le"))
@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class FicheObstetricale extends StructureEntity {
    public enum EtatMatrimonial { CELIBATAIRE, MARIEE_MONOGAME, MARIEE_POLYGAME, UNION_LIBRE, DIVORCEE, VEUVE }
    public enum GroupeSanguin { A, B, AB, O }
    public enum Rhesus { POSITIF, NEGATIF }
    public enum Resultat { NEGATIF, POSITIF, NON_FAIT }
    public enum Vih { NEGATIF, POSITIF, INDETERMINE, NON_FAIT }
    public enum Muqueuses { COLOREES, PALES, TRES_PALES, ICTERIQUES }
    public enum HauteurPresentation { MOBILE, AMORCEE, FIXEE, ENGAGEE, PARTIE_BASSE }
    public enum DirectionCol { POSTERIEUR, CENTRE, ANTERIEUR }
    public enum EtatMembranes { INTACTES, ROMPUES }
    public enum Bassin { NORMAL, LIMITE, RETRECI, ASYMETRIQUE }
    public enum Pronostic { VOIE_NATURELLE, EPREUVE_TRAVAIL, CESARIENNE }
    public enum Rupture { RSM, RAM }
    public enum Liquide { CLAIR, TEINTE, SANGLANT }
    public enum TypeDelivrance { NATURELLE, ACTIVE, ARTIFICIELLE }
    public enum InsertionCordon { CENTRALE, PARACENTRALE, MARGINALE, VELAMENTEUSE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false, updatable = false)
    private Grossesse grossesse;

    /** Numéro du dossier obstétrical (OBS-2026-00001), donné à la création, propre à la structure. */
    @Column(nullable = false, length = 20, updatable = false)
    private String numero;

    // ------------------------------------------------------------ Admission et référence
    @Column(length = 60) private String salle;
    @Column(length = 30) private String lit;
    @Column(length = 150) private String adresseePar;
    @Column(length = 300) private String motifReference;
    @Column(length = 2000) private String resume;
    private Instant entreeLe;
    private Instant sortieLe;

    // ------------------------------------------------------------ La femme
    @Column(length = 60) private String ethnie;
    @Column(length = 100) private String profession;
    @Enumerated(EnumType.STRING) @Column(length = 20) private EtatMatrimonial etatMatrimonial;
    private Integer nombreCoepouses;
    @Column(length = 60) private String nationalite;
    @Enumerated(EnumType.STRING) @Column(length = 2) private GroupeSanguin groupeSanguin;
    @Enumerated(EnumType.STRING) @Column(length = 8) private Rhesus rhesus;
    @Enumerated(EnumType.STRING) @Column(length = 10) private Resultat testEmmel;
    @Column(length = 10) private String electrophorese;
    @Enumerated(EnumType.STRING) @Column(length = 12) private Vih serologieVih;

    // ------------------------------------------------------------ Le procréateur
    @Column(length = 80) private String pereNom;
    @Column(length = 80) private String perePrenom;
    private Integer pereAge;
    @Column(length = 60) private String pereEthnie;
    @Column(length = 200) private String pereAdresse;
    @Column(length = 100) private String pereProfession;
    @Column(length = 60) private String pereNationalite;
    @Column(length = 30) private String pereTelephone;
    @Enumerated(EnumType.STRING) @Column(length = 2) private GroupeSanguin pereGroupeSanguin;
    @Enumerated(EnumType.STRING) @Column(length = 8) private Rhesus pereRhesus;
    @Enumerated(EnumType.STRING) @Column(length = 10) private Resultat pereTestEmmel;
    @Column(length = 10) private String pereElectrophorese;
    @Enumerated(EnumType.STRING) @Column(length = 12) private Vih pereSerologieVih;

    // ------------------------------------------------------------ Antécédents
    @Column(length = 1000) private String atcdMedicaux;
    @Column(length = 1000) private String atcdChirurgicaux;
    @Column(length = 1000) private String atcdFamiliaux;
    @Column(length = 1000) private String atcdGynecologiques;

    // ------------------------------------------------------------ Grossesse actuelle : examen médical
    @Column(length = 300) private String interventionIntergenesique;
    private Double poidsAvantGrossesse;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    @Enumerated(EnumType.STRING) @Column(length = 12) private Muqueuses muqueuses;
    @Column(length = 300) private String appareilCardio;
    @Column(length = 300) private String appareilRespiratoire;
    @Column(length = 300) private String appareilDigestif;
    @Column(length = 300) private String appareilUrinaire;
    @Column(length = 300) private String appareilLocomoteur;

    // ------------------------------------------------------------ Entrée en salle de travail : examen à l'entrée
    private Instant entreeSalleTravail;
    @Column(length = 120) private String surveillancePar;
    @Column(length = 120) private String accouchementPar;
    @Column(length = 300) private String inspection;
    @Column(length = 300) private String palpation;
    private Double hauteurUterine;
    private Integer bruitsCoeur;
    @Column(length = 60) private String presentationNature;
    @Column(length = 60) private String presentationOrientation;
    @Enumerated(EnumType.STRING) @Column(length = 12) private HauteurPresentation presentationHauteur;
    @Column(length = 30) private String colLongueur;
    @Enumerated(EnumType.STRING) @Column(length = 10) private DirectionCol colDirection;
    private Integer colDilatation;
    @Enumerated(EnumType.STRING) @Column(length = 8) private EtatMembranes membranes;
    private Instant membranesRompuesLe;
    private Double bassinBiCrete;
    private Double bassinBitrochanterien;
    private Double bassinConjugueeExterne;
    @Enumerated(EnumType.STRING) @Column(length = 12) private Bassin bassin;
    private Double tailleEntree;
    private Double poidsEntree;
    private Integer entreeSystolique;
    private Integer entreeDiastolique;
    private Double temperatureEntree;
    private Boolean oedemes;
    private Boolean anemie;
    @Column(length = 200) private String coeur;
    @Column(length = 200) private String poumons;
    @Enumerated(EnumType.STRING) @Column(length = 16) private Pronostic pronostic;

    // ------------------------------------------------------------ Marche du travail
    private Instant dilatationDebut;
    private Instant dilatationFin;
    @Enumerated(EnumType.STRING) @Column(length = 4) private Rupture rupture;
    private Instant ruptureLe;
    @Enumerated(EnumType.STRING) @Column(length = 10) private Liquide liquide;
    @Enumerated(EnumType.STRING) @Column(length = 12) private HauteurPresentation hauteurPresentationTravail;
    private Instant expulsionDebut;
    private Instant expulsionFin;
    private Boolean episiotomie;
    @Column(length = 1000) private String therapeutiques;

    // ------------------------------------------------------------ Délivrance et examen du délivre
    private Instant delivranceLe;
    @Enumerated(EnumType.STRING) @Column(length = 12) private TypeDelivrance typeDelivrance;
    private Integer pertesSang;
    private Boolean placentaIntegre;
    private Integer placentaPoids;
    @Column(length = 300) private String placentaAnomalies;
    private Boolean membranesIntegres;
    private Double pointRupture;
    private Double cordonLongueur;
    @Enumerated(EnumType.STRING) @Column(length = 12) private InsertionCordon cordonInsertion;
    @Column(length = 300) private String cordonAnomalies;

    // ------------------------------------------------------------ Intervention (césarienne ou autre geste)
    private LocalDate interventionLe;
    @Column(length = 150) private String interventionNature;
    @Column(length = 500) private String interventionIndications;
    private Instant entreeBloc;
    private Instant debutIntervention;
    private Instant extractionFoetus;
    private Instant finIntervention;
    @Column(length = 120) private String operateur;
    @Column(length = 120) private String aide;
    @Column(length = 120) private String anesthesiste;
    @Column(length = 4000) private String compteRenduOperatoire;

    /** Étapes déjà validées, séparées par des virgules (ADMISSION, IDENTITE…), pour guider la saisie. */
    @Column(length = 200) private String etapesValidees;

    @JsonIgnore private Long creePar;
    private Instant creeLe;
    private Instant modifieLe;
    @Column(length = 120) private String modifiePar;

    @Version
    @JsonIgnore
    private Long version;

    protected FicheObstetricale() { }

    FicheObstetricale(Grossesse grossesse, String numero, Long auteur) {
        this.grossesse = grossesse;
        this.numero = numero;
        this.creePar = auteur;
        this.creeLe = Instant.now();
    }
}
