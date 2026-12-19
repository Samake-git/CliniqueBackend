package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Maternite.Obstetrique.Antecedent;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * Grossesse suivie par la structure : date des dernières règles ou terme échographique, antécédents obstétricaux, antécédents
 * cochés par grande famille et facteurs de risque. Une patiente n'a qu'une grossesse en cours à la fois.
 */
@Entity
@Table(name = "grossesse", indexes = {
        @Index(name = "idx_grossesse_statut_terme", columnList = "tenant_id, statut, terme_prevu"),
        @Index(name = "idx_grossesse_patient", columnList = "tenant_id, patient_id"),
        @Index(name = "idx_grossesse_fin", columnList = "tenant_id, fin_le")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Grossesse extends StructureEntity {
    /** Durée de référence d'une grossesse : 280 jours (40 SA) depuis la date des dernières règles. */
    static final int DUREE_JOURS = 280;

    public enum Statut { EN_COURS, ACCOUCHEE, INTERROMPUE }

    public enum Risque {
        AGE_EXTREME("Âge < 18 ans ou > 35 ans"), GRANDE_MULTIPARE("Grande multiparité (≥ 5)"), UTERUS_CICATRICIEL("Utérus cicatriciel"),
        IIG_COURT("Intervalle intergénésique court (< 2 ans)"),
        ANTECEDENT_MORT_NE("Antécédent de mort-né ou de décès néonatal"), ANTECEDENT_HEMORRAGIE("Antécédent d’hémorragie de la délivrance"),
        HTA("Hypertension artérielle"), DIABETE("Diabète"), DREPANOCYTOSE("Drépanocytose"), ASTHME("Asthme"), CARDIOPATHIE("Cardiopathie"),
        VIH("Infection à VIH"), GROSSESSE_MULTIPLE("Grossesse multiple"), PETITE_TAILLE("Taille < 1,50 m"), ANEMIE("Anémie sévère");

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
    /** Antécédents cochés (codes {@link Antecedent}). */
    @Column(length = 1000)
    private String antecedentsCoches;
    /** Date du dernier accouchement, pour calculer l'intervalle intergénésique. */
    private LocalDate dernierAccouchement;
    /** Doses de vaccin antitétanique (VAT) reçues avant cette grossesse, d'après le carnet. */
    private Integer vatAnterieures;
    /** Taille de la mère en cm. */
    private Integer tailleMere;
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
        this.facteursRisque = Obstetrique.coder(risques);
        this.antecedents = antecedents;
    }

    void completer(Set<Antecedent> coches, LocalDate dernierAccouchement, Integer vatAnterieures, Integer tailleMere) {
        this.antecedentsCoches = Obstetrique.coder(coches);
        this.dernierAccouchement = dernierAccouchement;
        this.vatAnterieures = vatAnterieures;
        this.tailleMere = tailleMere;
    }

    void cocher(Set<Antecedent> coches) { this.antecedentsCoches = Obstetrique.coder(coches); }

    void ajouterRisques(Set<Risque> risques) {
        Set<Risque> tous = risques();
        tous.addAll(risques);
        this.facteursRisque = Obstetrique.coder(tous);
    }

    public Set<Risque> risques() { return Obstetrique.decoder(facteursRisque, Risque.class); }

    public Set<Antecedent> coches() { return Obstetrique.decoder(antecedentsCoches, Antecedent.class); }

    public int vat() { return vatAnterieures == null ? 0 : vatAnterieures; }

    /** Date de début théorique (DDR, ou terme échographique moins 280 jours). */
    public LocalDate debut() { return ddr != null ? ddr : termePrevu.minusDays(DUREE_JOURS); }

    /** Âge gestationnel en jours à une date donnée. */
    public int ageGestationnel(LocalDate jour) { return (int) ChronoUnit.DAYS.between(debut(), jour); }

    /** Intervalle intergénésique en mois (du dernier accouchement au début de cette grossesse), sinon vide. */
    public Integer intervalleMois() {
        return dernierAccouchement == null ? null : (int) ChronoUnit.MONTHS.between(dernierAccouchement, debut());
    }

    public boolean enCours() { return statut == Statut.EN_COURS; }

    void accoucher(LocalDate jour) {
        this.statut = Statut.ACCOUCHEE;
        this.finLe = jour;
    }

    void dater(LocalDate jour) { this.finLe = jour; }

    void interrompre(LocalDate jour, String motif) {
        this.statut = Statut.INTERROMPUE;
        this.finLe = jour;
        this.motifInterruption = motif;
    }
}
