package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.ReglementFacture;
import Gestion.Clinique.Samake.Model.StructureEntity;
import java.time.Instant;

/** Encaissement d'un séjour (acompte pendant l'hospitalisation ou solde à la sortie). */
@Entity
@Table(name = "reglement_sejour", uniqueConstraints = @UniqueConstraint(columnNames = {"sejour_id", "reference_saisie"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReglementSejour extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sejour_id", nullable = false)
    private Sejour sejour;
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

    public ReglementSejour(Sejour sejour, String referenceSaisie, long montant, ReglementFacture.Mode mode, Long caissierId,
                           String referenceExterne) {
        this.sejour = sejour;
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
