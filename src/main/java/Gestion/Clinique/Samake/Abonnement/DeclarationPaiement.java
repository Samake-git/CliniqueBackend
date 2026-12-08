package Gestion.Clinique.Samake.Abonnement;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Paiement déclaré par une structure : elle a payé par un moyen Keneyaso, saisit la référence et joint le justificatif.
 * Keneyaso vérifie l'encaissement puis valide (la facture est réglée) ou refuse avec un motif.
 */
@Entity
@Table(name = "declaration_paiement", indexes = {
    @Index(name = "ix_declaration_statut", columnList = "statut"),
    @Index(name = "ix_declaration_structure", columnList = "structure_id"),
    @Index(name = "ix_declaration_facture", columnList = "facture_id, statut")
})
@Getter
@Setter
public class DeclarationPaiement {
    public enum Statut { A_VERIFIER, VALIDEE, REFUSEE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "structure_id", nullable = false)
    private Long structureId;
    @Column(name = "facture_id", nullable = false)
    private Long factureId;
    @Column(name = "moyen_id", nullable = false)
    private Long moyenId;
    /** Copie du libellé du moyen au moment de la déclaration. */
    @Column(nullable = false, length = 80)
    private String moyenLibelle;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaiementAbonnement.Moyen moyenType;
    @Column(nullable = false)
    private long montant;
    @Column(nullable = false, length = 3)
    private String devise;
    @Column(nullable = false, length = 120)
    private String reference;
    @Column(length = 500)
    private String commentaire;
    @Column(nullable = false, length = 160)
    private String justificatifNom;
    @Column(nullable = false, length = 60)
    private String justificatifType;
    /** Taille du fichier en octets ; le contenu est dans {@link JustificatifPaiement}. */
    @Column(nullable = false)
    private int justificatifTaille;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Statut statut = Statut.A_VERIFIER;
    @Column(nullable = false)
    private Instant declareLe;
    @Column(nullable = false, length = 255)
    private String declarePar;
    private Instant verifieLe;
    @Column(length = 255)
    private String verifiePar;
    @Column(length = 255)
    private String motifRefus;
    private Long paiementId;
}
