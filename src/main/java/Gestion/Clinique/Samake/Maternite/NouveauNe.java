package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Enfant né d'un accouchement : état à la naissance, mensurations, Apgar, soins essentiels du nouveau-né recommandés par l'OMS
 * (séchage, peau à peau, mise au sein, soins du cordon et des yeux, vitamine K), vaccins de naissance et prophylaxie PTME.
 */
@Entity
@Table(name = "nouveau_ne", indexes = {
        @Index(name = "idx_nouveau_ne_accouchement", columnList = "tenant_id, accouchement_id"),
        @Index(name = "idx_nouveau_ne_patient", columnList = "tenant_id, patient_id")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NouveauNe extends StructureEntity {
    public enum Sexe { M, F, INDETERMINE }
    public enum Issue { VIVANT, MORT_NE_FRAIS, MORT_NE_MACERE, DECEDE_NEONATAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "accouchement_id", nullable = false)
    private Accouchement accouchement;
    private int rang;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Sexe sexe;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Issue issue;
    private Integer poids;
    private Double taille;
    private Double perimetreCranien;
    /** Périmètre thoracique (cm), bosse séro-sanguine et lésions traumatiques : examen de la fiche d'accouchement. */
    private Double perimetreThoracique;
    private Boolean bosseSeroSanguine;
    @Column(length = 300)
    private String lesionsTraumatiques;
    private Double temperature;
    private Integer apgar1;
    private Integer apgar5;
    private Integer apgar10;
    private boolean reanimation;
    private boolean allaitementPrecoce;
    private boolean vitamineK;
    private boolean vaccinsNaissance;
    private Boolean sechage;
    private Boolean peauAPeau;
    private Boolean soinsCordon;
    private Boolean soinsYeux;
    private Boolean bcg;
    private Boolean polio0;
    private Boolean hepatiteB0;
    private Boolean prophylaxieArv;
    private Boolean refere;
    @Column(length = 300)
    private String malformation;
    @Column(length = 500)
    private String observations;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id")
    private Patient patient;

    NouveauNe(Accouchement accouchement, int rang, Sexe sexe, Issue issue) {
        this.accouchement = accouchement;
        this.rang = rang;
        this.sexe = sexe;
        this.issue = issue;
    }

    void etat(Sexe sexe, Issue issue) {
        this.sexe = sexe;
        this.issue = issue;
    }

    void mesures(Integer poids, Double taille, Double perimetreCranien, Integer apgar1, Integer apgar5, Integer apgar10) {
        this.poids = poids;
        this.taille = taille;
        this.perimetreCranien = perimetreCranien;
        this.apgar1 = apgar1;
        this.apgar5 = apgar5;
        this.apgar10 = apgar10;
    }

    void soins(boolean reanimation, boolean allaitementPrecoce, boolean vitamineK, boolean vaccinsNaissance, String observations) {
        this.reanimation = reanimation;
        this.allaitementPrecoce = allaitementPrecoce;
        this.vitamineK = vitamineK;
        this.vaccinsNaissance = vaccinsNaissance;
        this.observations = observations;
    }

    void soinsEssentiels(Double temperature, Boolean sechage, Boolean peauAPeau, Boolean soinsCordon, Boolean soinsYeux, Boolean bcg,
                         Boolean polio0, Boolean hepatiteB0, Boolean prophylaxieArv, Boolean refere, String malformation) {
        this.temperature = temperature;
        this.sechage = sechage;
        this.peauAPeau = peauAPeau;
        this.soinsCordon = soinsCordon;
        this.soinsYeux = soinsYeux;
        this.bcg = bcg;
        this.polio0 = polio0;
        this.hepatiteB0 = hepatiteB0;
        this.prophylaxieArv = prophylaxieArv;
        this.refere = refere;
        this.malformation = malformation;
        if (bcg != null || polio0 != null) this.vaccinsNaissance = Boolean.TRUE.equals(bcg) && Boolean.TRUE.equals(polio0);
    }

    void rattacher(Patient patient) { this.patient = patient; }

    void examenNaissance(Double perimetreThoracique, Boolean bosse, String lesions) {
        this.perimetreThoracique = perimetreThoracique;
        this.bosseSeroSanguine = bosse;
        this.lesionsTraumatiques = lesions;
    }

    public boolean vivant() { return issue == Issue.VIVANT; }

    /** Petit poids de naissance : moins de 2 500 g. */
    public boolean petitPoids() { return poids != null && poids < 2500; }

    /** Hypothermie du nouveau-né : moins de 36,5 °C. */
    public boolean hypothermie() { return temperature != null && temperature < 36.5; }
}
