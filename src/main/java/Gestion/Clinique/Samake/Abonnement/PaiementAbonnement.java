package Gestion.Clinique.Samake.Abonnement;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "paiement_abonnement", indexes = {
    @Index(name = "ix_paiement_abonnement_structure", columnList = "structure_id"),
    @Index(name = "ix_paiement_abonnement_statut", columnList = "statut")
})
@Getter
@Setter
public class PaiementAbonnement {
    public enum Moyen {
        ORANGE_MONEY(true), MOOV_MONEY(true), ESPECES(false), VIREMENT(false), CHEQUE(false);
        private final boolean mobileMoney;
        Moyen(boolean mobileMoney) { this.mobileMoney = mobileMoney; }
        public boolean mobileMoney() { return mobileMoney; }
    }
    public enum Statut { EN_ATTENTE, REUSSI, ECHOUE, EXPIRE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    private Long version;
    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    @JoinColumn(name = "facture_id")
    private FactureAbonnement facture;
    @Column(name = "structure_id", nullable = false)
    private Long structureId;
    private long montant;
    @Column(nullable = false, length = 3)
    private String devise = "XOF";
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Moyen moyen;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut = Statut.EN_ATTENTE;
    @Column(length = 20)
    private String telephone;
    /** Référence unique transmise à l'opérateur : c'est elle qui relie sa notification à ce paiement. */
    @Column(nullable = false, unique = true, length = 40)
    private String referenceInterne;
    @Column(length = 120)
    private String referenceOperateur;
    @Column(unique = true, length = 30)
    private String recuNumero;
    @Column(nullable = false)
    private Instant initieLe;
    private Instant confirmeLe;
    @Column(length = 255)
    private String message;
    /** Paiement reçu mais non appliqué (facture déjà réglée ou annulée, montant différent) : à régulariser. */
    @Column(length = 255)
    private String anomalie;
    @Column(length = 255)
    private String enregistrePar;
    /** Effet produit sur l'abonnement (ex. « Abonnement prolongé jusqu'au 31/01/2027 »). */
    @Column(length = 255)
    private String effet;
}
