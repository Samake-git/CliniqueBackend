package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Facture émise par la plateforme Keneyaso à une structure de santé pour son abonnement.
 * Donnée de la plateforme (pas une donnée clinique) : elle n'est pas cloisonnée par tenant Hibernate
 * mais toujours filtrée explicitement par {@link #structureId}.
 */
@Entity
@Table(name = "facture_abonnement", indexes = {
    @Index(name = "ix_facture_abonnement_structure", columnList = "structure_id, statut")
})
@Getter
@Setter
public class FactureAbonnement {
    /** CONSOMMATION : usage du mois écoulé au-delà des unités incluses, facturé à terme échu. */
    public enum Nature { SOUSCRIPTION, RENOUVELLEMENT, ACTIVATION, CONSOMMATION }
    public enum Statut { EMISE, PAYEE, ANNULEE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    private Long version;
    @Column(unique = true, length = 30)
    private String numero;
    @Column(name = "structure_id", nullable = false)
    private Long structureId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Nature nature;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.EMISE;
    /** Module concerné pour une facture d'activation. */
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private ModuleStructure module;
    @Column(nullable = false)
    private LocalDate periodeDebut;
    @Column(nullable = false)
    private LocalDate periodeFin;
    /** Durée facturée en mois (0 pour un prorata). */
    private int mois;
    @Column(nullable = false)
    private LocalDate dateEmission;
    @Column(nullable = false)
    private LocalDate dateEcheance;
    private long montantHt;
    private int tauxTva;
    private long montantTva;
    private long montantTtc;
    @Column(nullable = false, length = 3)
    private String devise = "XOF";
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "facture_abonnement_ligne", joinColumns = @JoinColumn(name = "facture_id"))
    @OrderColumn(name = "position")
    private List<LigneFactureAbonnement> lignes = new ArrayList<>();
    @Column(nullable = false)
    private Instant creeLe;
    @Column(length = 255)
    private String creePar;
    private Instant payeeLe;
    private Instant annuleeLe;
    @Column(length = 255)
    private String motifAnnulation;

    public boolean ouverte() { return statut == Statut.EMISE; }

    public boolean couvrePeriode() { return nature == Nature.SOUSCRIPTION || nature == Nature.RENOUVELLEMENT; }
}
