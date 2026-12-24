package Gestion.Clinique.Samake.Reeducation;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.ReglementFacture;
import Gestion.Clinique.Samake.Model.StructureEntity;
import java.time.Instant;

/** Encaissement d’un programme de rééducation : séance par séance, avance ou forfait. */
@Entity
@Table(name = "reglement_reeducation", uniqueConstraints = @UniqueConstraint(columnNames = {"programme_id", "reference_saisie"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReglementReeducation extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.RECU_KINE)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "programme_id", nullable = false)
    private ProgrammeReeducation programme;
    @Column(name = "reference_saisie", nullable = false, length = 36)
    private String referenceSaisie;
    private long montant;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReglementFacture.Mode mode;
    @Column(nullable = false)
    private Instant datePaiement;
    private Long caissierId;
    @Column(name = "reference_externe", length = 80)
    private String referenceExterne;
    private Instant annuleLe;
    private Long annulePar;
    @Column(length = 300)
    private String motifAnnulation;

    public ReglementReeducation(ProgrammeReeducation programme, String referenceSaisie, long montant, ReglementFacture.Mode mode, Long caissierId,
                           String referenceExterne) {
        this.programme = programme;
        this.referenceSaisie = referenceSaisie;
        this.montant = montant;
        this.mode = mode;
        this.caissierId = caissierId;
        this.referenceExterne = referenceExterne;
        this.datePaiement = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    public void annuler(Long caissierId, String motif) {
        this.annuleLe = Instant.now();
        this.annulePar = caissierId;
        this.motifAnnulation = motif;
    }
}
