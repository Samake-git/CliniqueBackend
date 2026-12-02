package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"facture_id", "reference_saisie"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReglementFacture extends StructureEntity  {
    public enum Mode { ESPECES, MOBILE_MONEY, CARTE, VIREMENT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "facture_id", nullable = false)
    private Facture facture;
    @Column(name = "reference_saisie", nullable = false, length = 36)
    private String referenceSaisie;
    private long montant;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Mode mode;
    @Column(nullable = false)
    private Instant datePaiement;
    private Long caissierId;
    /** Référence de l'opérateur ou de la banque (Mobile Money, virement, carte) pour rapprocher le relevé. */
    @Column(name = "reference_externe", length = 80)
    private String referenceExterne;
    private Instant annuleLe;
    private Long annulePar;
    @Column(length = 300)
    private String motifAnnulation;

    public ReglementFacture(Facture facture, String referenceSaisie, long montant, Mode mode, Long caissierId,
                            String referenceExterne) {
        this.referenceExterne = referenceExterne;
        this.facture = facture;
        this.referenceSaisie = referenceSaisie;
        this.montant = montant;
        this.mode = mode;
        this.caissierId = caissierId;
        this.datePaiement = Instant.now();
    }

    public void annuler(Long caissierId, String motif) {
        this.annuleLe = Instant.now();
        this.annulePar = caissierId;
        this.motifAnnulation = motif;
    }
}
