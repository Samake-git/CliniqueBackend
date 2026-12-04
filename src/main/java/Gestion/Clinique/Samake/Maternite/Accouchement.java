package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Accouchement d'une grossesse suivie : déroulement, délivrance, état de la mère. Les enfants sont des {@link NouveauNe}. */
@Entity
@Table(name = "accouchement", uniqueConstraints = @UniqueConstraint(name = "uk_accouchement_grossesse", columnNames = {"tenant_id", "grossesse_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Accouchement extends StructureEntity {
    public enum Mode { VOIE_BASSE, VENTOUSE, FORCEPS, CESARIENNE }
    public enum Delivrance { DIRIGEE, NATURELLE, ARTIFICIELLE, CESARIENNE }
    public enum Perinee { INTACT, EPISIOTOMIE, DECHIRURE_SIMPLE, DECHIRURE_COMPLETE }
    public enum EtatMere { BON, SURVEILLANCE, TRANSFEREE, DECEDEE }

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
    private Integer dureeTravail;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Delivrance delivrance;
    private Integer perteSanguine;
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Perinee perinee;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EtatMere etatMere;
    @Column(length = 1000)
    private String complications;
    @Column(length = 120)
    private String accoucheur;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sejour_id")
    private Sejour sejour;
    private Long auteur;
    private Instant creeLe;

    Accouchement(Grossesse grossesse, Instant survenuLe, int ageGestationnel, Mode mode, EtatMere etatMere, Long auteur) {
        this.grossesse = grossesse;
        this.survenuLe = survenuLe;
        this.ageGestationnel = ageGestationnel;
        this.mode = mode;
        this.etatMere = etatMere;
        this.auteur = auteur;
        this.creeLe = Instant.now();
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

    /** Hémorragie du post-partum : perte sanguine d'au moins 500 mL. */
    public boolean hemorragie() { return perteSanguine != null && perteSanguine >= 500; }
}
