package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;
import Gestion.Clinique.Samake.Model.ReglementFacture;
import java.time.Instant;

/** Paiement reçu d'un organisme pour un bordereau (virement ou chèque en général). */
@Entity
@Table(name = "recouvrement_assurance", uniqueConstraints = @UniqueConstraint(columnNames = {"bordereau_id", "reference_saisie"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Recouvrement extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bordereau_id", nullable = false)
    private Bordereau bordereau;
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

    public Recouvrement(Bordereau bordereau, String referenceSaisie, long montant, ReglementFacture.Mode mode, Long caissierId,
                        String referenceExterne) {
        this.bordereau = bordereau;
        this.referenceSaisie = referenceSaisie;
        this.montant = montant;
        this.mode = mode;
        this.caissierId = caissierId;
        this.referenceExterne = referenceExterne;
        this.datePaiement = Instant.now();
    }

    public void annuler(Long caissierId, String motif) {
        this.annuleLe = Instant.now();
        this.annulePar = caissierId;
        this.motifAnnulation = motif;
    }
}
