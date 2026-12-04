package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Grossesse suivie par la structure : date des dernières règles ou terme échographique, antécédents obstétricaux
 * et facteurs de risque. Une patiente n'a qu'une grossesse en cours à la fois.
 */
@Entity
@Table(name = "grossesse")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Grossesse extends StructureEntity {
    /** Durée de référence d'une grossesse : 280 jours (40 SA) depuis la date des dernières règles. */
    static final int DUREE_JOURS = 280;

    public enum Statut { EN_COURS, ACCOUCHEE, INTERROMPUE }

    public enum Risque {
        AGE_EXTREME("Âge < 18 ans ou > 35 ans"), GRANDE_MULTIPARE("Grande multiparité (≥ 5)"), UTERUS_CICATRICIEL("Utérus cicatriciel"),
        ANTECEDENT_MORT_NE("Antécédent de mort-né ou de décès néonatal"), ANTECEDENT_HEMORRAGIE("Antécédent d’hémorragie de la délivrance"),
        HTA("Hypertension artérielle"), DIABETE("Diabète"), DREPANOCYTOSE("Drépanocytose"), VIH("Infection à VIH"),
        GROSSESSE_MULTIPLE("Grossesse multiple"), PETITE_TAILLE("Taille < 1,50 m"), ANEMIE("Anémie sévère");

        public final String libelle;

        Risque(String libelle) { this.libelle = libelle; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    private LocalDate ddr;
    @Column(nullable = false)
    private LocalDate termePrevu;
    private int gestite;
    private int parite;
    private int enfantsVivants;
    private int avortements;
    private int cesariennes;
    @Column(length = 400)
    private String facteursRisque;
    @Column(length = 1000)
    private String antecedents;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut;
    private Instant ouverteLe;
    private Long ouvertePar;
    private LocalDate finLe;
    @Column(length = 300)
    private String motifInterruption;
    @Version
    private Long version;

    Grossesse(Patient patient, Long auteur) {
        this.patient = patient;
        this.statut = Statut.EN_COURS;
        this.ouverteLe = Instant.now();
        this.ouvertePar = auteur;
    }

    void renseigner(LocalDate ddr, LocalDate termePrevu, int gestite, int parite, int enfantsVivants, int avortements, int cesariennes,
                    Set<Risque> risques, String antecedents) {
        this.ddr = ddr;
        this.termePrevu = termePrevu;
        this.gestite = gestite;
        this.parite = parite;
        this.enfantsVivants = enfantsVivants;
        this.avortements = avortements;
        this.cesariennes = cesariennes;
        this.facteursRisque = risques.isEmpty() ? null : risques.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
        this.antecedents = antecedents;
    }

    public Set<Risque> risques() {
        if (facteursRisque == null || facteursRisque.isBlank()) return EnumSet.noneOf(Risque.class);
        return Arrays.stream(facteursRisque.split(",")).map(Risque::valueOf).collect(Collectors.toCollection(() -> EnumSet.noneOf(Risque.class)));
    }

    /** Date de début théorique (DDR, ou terme échographique moins 280 jours). */
    public LocalDate debut() { return ddr != null ? ddr : termePrevu.minusDays(DUREE_JOURS); }

    /** Âge gestationnel en jours à une date donnée. */
    public int ageGestationnel(LocalDate jour) { return (int) ChronoUnit.DAYS.between(debut(), jour); }

    public boolean enCours() { return statut == Statut.EN_COURS; }

    void accoucher(LocalDate jour) {
        this.statut = Statut.ACCOUCHEE;
        this.finLe = jour;
    }

    void interrompre(LocalDate jour, String motif) {
        this.statut = Statut.INTERROMPUE;
        this.finLe = jour;
        this.motifInterruption = motif;
    }
}
