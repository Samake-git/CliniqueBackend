package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;
import java.time.Instant;

/**
 * Prise en charge d'une facture de visite, d'une ordonnance ou d'un séjour par un organisme. La part de l'organisme est
 * recalculée tant que le document vit ; elle est figée quand la prise en charge entre dans un bordereau.
 */
@Entity
@Table(name = "prise_en_charge", uniqueConstraints = @UniqueConstraint(name = "uk_prise_en_charge_document",
        columnNames = {"tenant_id", "source", "source_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PriseEnCharge extends StructureEntity {
    public enum Source { FACTURE, ORDONNANCE, SEJOUR }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Source source;
    /** Ticket de la visite, numéro d'ordonnance ou numéro de séjour. */
    @Column(name = "source_id", nullable = false)
    private Long sourceId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "couverture_id", nullable = false)
    private Couverture couverture;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organisme_id", nullable = false)
    private Organisme organisme;
    private int taux;
    private Long plafond;
    /** Numéro du bon ou de l'accord de prise en charge délivré par l'organisme. */
    @Column(length = 60)
    private String numeroBon;
    @Column(length = 200)
    private String patient;
    private Instant creeLe;
    private Long creePar;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bordereau_id")
    private Bordereau bordereau;
    private long montantDocument;
    private long montantAssureur;
    private long montantRejete;
    @Column(length = 300)
    private String motifRejet;

    public PriseEnCharge(Source source, Long sourceId, Couverture couverture, String numeroBon, String patient, Long creePar) {
        this.source = source;
        this.sourceId = sourceId;
        this.couverture = couverture;
        this.organisme = couverture.getConvention().getOrganisme();
        this.taux = couverture.getConvention().taux(source);
        this.plafond = couverture.getConvention().getPlafondParDocument();
        this.numeroBon = numeroBon;
        this.patient = patient;
        this.creePar = creePar;
        this.creeLe = Instant.now();
    }

    /** Part de l'organisme pour un document de ce montant : arrondie à l'inférieur, puis plafonnée. */
    public long partPour(long total) {
        if (bordereau != null) return montantAssureur;
        long part = Math.max(0, total) * taux / 100;
        return plafond == null ? part : Math.min(part, plafond);
    }

    public void figer(Bordereau bordereau, long total) {
        this.montantAssureur = partPour(total);
        this.montantDocument = total;
        this.bordereau = bordereau;
        this.montantRejete = 0;
        this.motifRejet = null;
    }

    public void liberer() {
        this.bordereau = null;
        this.montantAssureur = 0;
        this.montantDocument = 0;
        this.montantRejete = 0;
        this.motifRejet = null;
    }

    public void rejeter(long montant, String motif) {
        this.montantRejete = montant;
        this.motifRejet = montant == 0 ? null : motif;
    }

    public long montantAccepte() { return montantAssureur - montantRejete; }
}
