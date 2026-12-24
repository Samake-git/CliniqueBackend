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
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.REGLEMENT)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;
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
        this.datePaiement = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }

    public void annuler(Long caissierId, String motif) {
        this.annuleLe = Instant.now();
        this.annulePar = caissierId;
        this.motifAnnulation = motif;
    }
}
