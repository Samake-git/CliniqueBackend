package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Consultation postnatale (CPoN), après les six heures de suites de couches : examen de la mère (tension, température, utérus,
 * lochies, seins, périnée ou cicatrice, humeur), prévention, planification familiale et examen de l'enfant. Repères OMS : J1 à J3,
 * J7 à J14 et 6 semaines.
 */
@Entity
@Table(name = "consultation_postnatale", indexes = @Index(name = "idx_cpon_grossesse", columnList = "tenant_id, grossesse_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsultationPostnatale extends StructureEntity {
    public enum Lochies { NORMALES, ABONDANTES, FETIDES }
    public enum Allaitement { EXCLUSIF, MIXTE, ARTIFICIEL, DIFFICULTES }
    public enum Seins { NORMAUX, ENGORGEMENT, CREVASSES, ABCES }
    public enum Cicatrice { BONNE, INFECTEE, DESUNIE, NON_CONCERNEE }
    public enum Cordon { PROPRE, INFECTE, TOMBE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    @Column(nullable = false)
    private LocalDate faiteLe;
    private int joursApres;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private Integer pouls;
    private Double temperature;
    private Double hemoglobine;
    private Boolean involutionNormale;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Lochies lochies;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Seins seins;
    @Enumerated(EnumType.STRING)
    @Column(length = 14)
    private Cicatrice cicatrice;
    private Boolean signesDepression;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Allaitement allaitement;
    private Boolean ferDonne;
    private Boolean vitamineA;
    @Column(length = 120)
    private String planification;
    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private ConsultationPf.Methode methodePf;
    private Integer poidsEnfant;
    private Double temperatureEnfant;
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Cordon cordon;
    private Boolean ictere;
    private Boolean vaccinsEnfantAJour;
    @Column(length = 500)
    private String etatEnfant;
    @Column(length = 1000)
    private String observations;
    private LocalDate prochainRendezVous;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    private Instant creeLe;

    ConsultationPostnatale(Grossesse grossesse, LocalDate faiteLe, int joursApres, Long auteur, String auteurNom) {
        this.grossesse = grossesse;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
        dater(faiteLe, joursApres);
    }

    void dater(LocalDate faiteLe, int joursApres) {
        this.faiteLe = faiteLe;
        this.joursApres = joursApres;
    }

    void examen(Integer systolique, Integer diastolique, Double temperature, Boolean involutionNormale, Lochies lochies,
                Allaitement allaitement, String planification, String etatEnfant, String observations) {
        this.tensionSystolique = systolique;
        this.tensionDiastolique = diastolique;
        this.temperature = temperature;
        this.involutionNormale = involutionNormale;
        this.lochies = lochies;
        this.allaitement = allaitement;
        this.planification = planification;
        this.etatEnfant = etatEnfant;
        this.observations = observations;
    }

    void complements(Integer pouls, Double hemoglobine, Seins seins, Cicatrice cicatrice, Boolean depression, Boolean fer, Boolean vitamineA,
                     ConsultationPf.Methode methodePf, Integer poidsEnfant, Double temperatureEnfant, Cordon cordon, Boolean ictere,
                     Boolean vaccins, LocalDate prochainRendezVous) {
        this.pouls = pouls;
        this.hemoglobine = hemoglobine;
        this.seins = seins;
        this.cicatrice = cicatrice;
        this.signesDepression = depression;
        this.ferDonne = fer;
        this.vitamineA = vitamineA;
        this.methodePf = methodePf;
        this.poidsEnfant = poidsEnfant;
        this.temperatureEnfant = temperatureEnfant;
        this.cordon = cordon;
        this.ictere = ictere;
        this.vaccinsEnfantAJour = vaccins;
        this.prochainRendezVous = prochainRendezVous;
    }
}
