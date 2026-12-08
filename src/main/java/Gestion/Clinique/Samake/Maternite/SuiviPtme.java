package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Prévention de la transmission mère-enfant du VIH (PTME) pour une grossesse : conseil et dépistage, traitement de la mère,
 * charge virale, prophylaxie et suivi de l'enfant exposé.
 */
@Entity
@Table(name = "suivi_ptme", uniqueConstraints = @UniqueConstraint(name = "uk_ptme_grossesse", columnNames = {"tenant_id", "grossesse_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SuiviPtme extends StructureEntity {
    public enum StatutVih {
        NON_TESTEE("Pas encore testée"), NEGATIVE("Négative"), POSITIVE_CONNUE("Positive, connue avant la grossesse"),
        POSITIVE_DEPISTEE("Positive, dépistée pendant la grossesse"), REFUS("Refus du test");

        public final String libelle;

        StatutVih(String libelle) { this.libelle = libelle; }

        public boolean positive() { return this == POSITIVE_CONNUE || this == POSITIVE_DEPISTEE; }
    }

    public enum Resultat { NON_FAIT, NEGATIF, POSITIF, EN_ATTENTE }

    public enum Observance { BONNE, MOYENNE, MAUVAISE }

    public enum AlimentationEnfant { ALLAITEMENT_EXCLUSIF, ALIMENTATION_ARTIFICIELLE, MIXTE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grossesse_id", nullable = false)
    private Grossesse grossesse;
    private boolean conseilPreTest;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutVih statut;
    private LocalDate dateDepistage;
    private boolean resultatAnnonce;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Resultat partenaire;
    private boolean sousArv;
    private LocalDate debutArv;
    @Column(length = 120)
    private String schemaArv;
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Observance observance;
    private Integer chargeVirale;
    private LocalDate dateChargeVirale;
    @Column(length = 120)
    private String prophylaxieEnfant;
    private LocalDate debutProphylaxie;
    private Boolean cotrimoxazoleEnfant;
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private AlimentationEnfant alimentation;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Resultat pcrEnfant;
    private LocalDate datePcr;
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Resultat serologie18Mois;
    @Column(length = 1000)
    private String observations;
    private Instant modifieLe;
    @Column(length = 120)
    private String modifiePar;

    SuiviPtme(Grossesse grossesse) {
        this.grossesse = grossesse;
        this.statut = StatutVih.NON_TESTEE;
    }

    void depistage(boolean conseil, StatutVih statut, LocalDate date, boolean annonce, Resultat partenaire) {
        this.conseilPreTest = conseil;
        this.statut = statut;
        this.dateDepistage = date;
        this.resultatAnnonce = annonce;
        this.partenaire = partenaire;
    }

    void traitement(boolean sousArv, LocalDate debut, String schema, Observance observance, Integer chargeVirale, LocalDate dateCv) {
        this.sousArv = sousArv;
        this.debutArv = debut;
        this.schemaArv = schema;
        this.observance = observance;
        this.chargeVirale = chargeVirale;
        this.dateChargeVirale = dateCv;
    }

    void enfant(String prophylaxie, LocalDate debut, Boolean cotrimoxazole, AlimentationEnfant alimentation, Resultat pcr, LocalDate datePcr,
                Resultat serologie, String observations, String auteur) {
        this.prophylaxieEnfant = prophylaxie;
        this.debutProphylaxie = debut;
        this.cotrimoxazoleEnfant = cotrimoxazole;
        this.alimentation = alimentation;
        this.pcrEnfant = pcr;
        this.datePcr = datePcr;
        this.serologie18Mois = serologie;
        this.observations = observations;
        this.modifieLe = Instant.now();
        this.modifiePar = auteur;
    }
}
