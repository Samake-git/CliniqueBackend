package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;
import Gestion.Clinique.Samake.Model.Patient;
import java.time.Instant;
import java.time.LocalDate;

/** Droits d'un patient auprès d'un organisme (carte d'assuré), sur une période. */
@Entity
@Table(name = "couverture_assurance", indexes = @Index(name = "ix_couverture_patient", columnList = "patient_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Couverture extends StructureEntity {
    public enum Qualite { ASSURE_PRINCIPAL, CONJOINT, ENFANT, AUTRE_AYANT_DROIT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "convention_id", nullable = false)
    private Convention convention;
    @Column(nullable = false, length = 60)
    private String numeroAssure;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Qualite qualite;
    /** Nom de l'assuré principal quand le patient est un ayant droit. */
    @Column(length = 160)
    private String assurePrincipal;
    @Column(nullable = false)
    private LocalDate debut;
    private LocalDate fin;
    private Instant creeLe;
    private Long creePar;
    private Instant resilieeLe;

    public Couverture(Patient patient, Convention convention, String numeroAssure, Qualite qualite, String assurePrincipal,
                      LocalDate debut, LocalDate fin, Long creePar) {
        this.patient = patient;
        this.convention = convention;
        this.numeroAssure = numeroAssure;
        this.qualite = qualite;
        this.assurePrincipal = assurePrincipal;
        this.debut = debut;
        this.fin = fin;
        this.creePar = creePar;
        this.creeLe = Instant.now();
    }

    public boolean valideLe(LocalDate jour) {
        return resilieeLe == null && !jour.isBefore(debut) && (fin == null || !jour.isAfter(fin));
    }

    public void resilier() { this.resilieeLe = Instant.now(); }
}
