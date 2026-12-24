package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Maternite.Obstetrique.Complication;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Set;

/**
 * Accouchement d'une grossesse suivie, avec les éléments recommandés par l'OMS : travail (début, rupture des membranes, liquide
 * amniotique, partogramme), expulsion, prise en charge active de la troisième période (GATPA), délivrance, périnée, complications
 * et traitements. Les enfants sont des {@link NouveauNe}.
 */
@Entity
@Table(name = "accouchement", indexes = @Index(name = "idx_accouchement_survenu", columnList = "tenant_id, survenu_le"), uniqueConstraints = @UniqueConstraint(name = "uk_accouchement_grossesse", columnNames = {"tenant_id", "grossesse_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Accouchement extends StructureEntity {
    public enum Mode { VOIE_BASSE, VENTOUSE, FORCEPS, CESARIENNE }
    public enum Delivrance { DIRIGEE, NATURELLE, ARTIFICIELLE, CESARIENNE }
    public enum Perinee { INTACT, EPISIOTOMIE, DECHIRURE_SIMPLE, DECHIRURE_COMPLETE }
    public enum EtatMere { BON, SURVEILLANCE, TRANSFEREE, DECEDEE }
    public enum Liquide { CLAIR, MECONIAL, SANGLANT, PURULENT, ABSENT }
    public enum Qualification { MEDECIN, SAGE_FEMME, INFIRMIER, MATRONE, AUTRE }
    public enum Uterotonique { OCYTOCINE, MISOPROSTOL, ERGOMETRINE, AUCUN }
    public enum Anesthesie { RACHIANESTHESIE, GENERALE, LOCALE, AUCUNE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    @Column(nullable = false)
    private Instant survenuLe;
    private int ageGestationnel;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Mode mode;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ConsultationPrenatale.Presentation presentation;
    // Travail
    private Instant debutTravail;
    private Instant ruptureMembranes;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Liquide liquide;
    private Integer dilatationAdmission;
    private Boolean partogramme;
    private Integer dureeTravail;
    private Integer dureeExpulsion;
    // Troisième période et délivrance
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Delivrance delivrance;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Uterotonique uterotonique;
    private Boolean tractionCordon;
    private Boolean massageUterin;
    private Boolean clampageTardif;
    private Boolean placentaComplet;
    private Boolean revisionUterine;
    private Integer perteSanguine;
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Perinee perinee;
    private Integer dechirureDegre;
    private Boolean suture;
    // Césarienne
    @Column(length = 300)
    private String indicationCesarienne;
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Anesthesie anesthesie;
    // Complications et traitements
    @Column(length = 400)
    private String complicationsCochees;
    private Boolean sulfateMagnesium;
    private Boolean antibiotiques;
    private Boolean transfusion;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EtatMere etatMere;
    @Column(length = 1000)
    private String complications;
    @Column(length = 120)
    private String accoucheur;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Qualification qualification;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sejour_id")
    private Sejour sejour;
    private Long auteur;
    private Instant creeLe;
    private Instant modifieLe;

    Accouchement(Grossesse grossesse, Instant survenuLe, int ageGestationnel, Mode mode, EtatMere etatMere, Long auteur) {
        this.grossesse = grossesse;
        this.auteur = auteur;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
        dater(survenuLe, ageGestationnel, mode, etatMere);
    }

    void dater(Instant survenuLe, int ageGestationnel, Mode mode, EtatMere etatMere) {
        this.survenuLe = survenuLe;
        this.ageGestationnel = ageGestationnel;
        this.mode = mode;
        this.etatMere = etatMere;
        if (creeLe != null && id != null) this.modifieLe = Instant.now();
    }

    void deroulement(ConsultationPrenatale.Presentation presentation, Integer dureeTravail, Delivrance delivrance, Integer perteSanguine,
                     Perinee perinee, String complications, String accoucheur, Sejour sejour) {
        this.presentation = presentation;
        this.dureeTravail = dureeTravail;
        this.delivrance = delivrance;
        this.perteSanguine = perteSanguine;
        this.perinee = perinee;
        this.complications = complications;
        this.accoucheur = accoucheur;
        this.sejour = sejour;
    }

    void travail(Instant debut, Instant rupture, Liquide liquide, Integer dilatation, Boolean partogramme, Integer expulsion,
                 Qualification qualification) {
        this.debutTravail = debut;
        this.ruptureMembranes = rupture;
        this.liquide = liquide;
        this.dilatationAdmission = dilatation;
        this.partogramme = partogramme;
        this.dureeExpulsion = expulsion;
        this.qualification = qualification;
    }

    void troisiemePeriode(Uterotonique uterotonique, Boolean traction, Boolean massage, Boolean clampageTardif, Boolean placentaComplet,
                          Boolean revision, Integer degre, Boolean suture) {
        this.uterotonique = uterotonique;
        this.tractionCordon = traction;
        this.massageUterin = massage;
        this.clampageTardif = clampageTardif;
        this.placentaComplet = placentaComplet;
        this.revisionUterine = revision;
        this.dechirureDegre = degre;
        this.suture = suture;
    }

    void traitements(String indication, Anesthesie anesthesie, Set<Complication> complications, Boolean magnesium, Boolean antibiotiques,
                     Boolean transfusion) {
        this.indicationCesarienne = indication;
        this.anesthesie = anesthesie;
        this.complicationsCochees = Obstetrique.coder(complications);
        this.sulfateMagnesium = magnesium;
        this.antibiotiques = antibiotiques;
        this.transfusion = transfusion;
    }

    public Set<Complication> listeComplications() { return Obstetrique.decoder(complicationsCochees, Complication.class); }

    /** GATPA complète : utérotonique dans la minute, traction contrôlée du cordon et massage utérin. */
    public boolean gatpa() {
        return uterotonique != null && uterotonique != Uterotonique.AUCUN && Boolean.TRUE.equals(tractionCordon) && Boolean.TRUE.equals(massageUterin);
    }

    /** Hémorragie du post-partum : perte sanguine d'au moins 500 mL (1 000 mL pour une césarienne). */
    public boolean hemorragie() {
        return perteSanguine != null && perteSanguine >= (mode == Mode.CESARIENNE ? 1000 : 500);
    }
}
