package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"detail_id", "reference_saisie"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Delivrance extends StructureEntity  {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "detail_id", nullable = false)
    private PrescriptionDetail detail;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lot_id", nullable = false)
    private LotPharmacie lot;
    @Column(name = "reference_saisie", length = 36, nullable = false)
    private String referenceSaisie;
    private int quantite;
    private int quantiteAutorisee;
    /** Prix de vente unitaire figé au moment de la délivrance (null pour l'historique antérieur). */
    private Long prixUnitaire;
    private Long auteur;
    private Instant horodatage;
    private Long annulePar;
    private Instant annuleLe;
    @Column(length = 300)
    private String motifAnnulation;

    public Delivrance(PrescriptionDetail detail, LotPharmacie lot, String referenceSaisie,
                      int quantite, int quantiteAutorisee, Long auteur, long prixUnitaire) {
        this.prixUnitaire = prixUnitaire;
        this.detail = detail;
        this.lot = lot;
        this.referenceSaisie = referenceSaisie;
        this.quantite = quantite;
        this.quantiteAutorisee = quantiteAutorisee;
        this.auteur = auteur;
        this.horodatage = Instant.now();
    }

    public long montant() { return prixUnitaire == null ? 0 : prixUnitaire * quantite; }

    public void annuler(Long auteur, String motif) {
        this.annulePar = auteur;
        this.annuleLe = Instant.now();
        this.motifAnnulation = motif;
    }
}
