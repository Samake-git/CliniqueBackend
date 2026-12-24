package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Changement du stock d'un lot hors vente et hors soins : périmé, cassé, inventaire… Jamais modifié ni effacé. */
@Entity
@Table(name = "mouvement_stock", indexes = @Index(name = "ix_mouvement_stock_fait_le", columnList = "tenant_id, fait_le"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MouvementStock extends StructureEntity {
    public enum Type {
        PERIME("Périmé"), CASSE("Cassé ou abîmé"), PERTE("Perdu ou volé"), USAGE_INTERNE("Utilisé par l’établissement"),
        RETOUR_FOURNISSEUR("Rendu au fournisseur"), INVENTAIRE("Inventaire");

        private final String libelle;
        Type(String libelle) { this.libelle = libelle; }
        public String libelle() { return libelle; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lot_id", nullable = false)
    private LotPharmacie lot;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Type type;
    /** Négatif pour une sortie, positif quand l'inventaire trouve plus d'unités que prévu. */
    private int variation;
    @Column(name = "stock_apres")
    private int stockApres;
    @Column(length = 300)
    private String motif;
    private Long auteur;
    @Column(name = "auteur_nom", length = 160)
    private String auteurNom;
    @Column(name = "fait_le", nullable = false)
    private Instant faitLe;

    public MouvementStock(LotPharmacie lot, Type type, int variation, String motif, Utilisateur auteur) {
        this.lot = lot;
        this.type = type;
        this.variation = variation;
        this.stockApres = lot.getDisponible();
        this.motif = motif;
        this.auteur = auteur.getId();
        String nom = ((auteur.getPrenom() == null ? "" : auteur.getPrenom()) + " " + (auteur.getNom() == null ? "" : auteur.getNom())).strip();
        this.auteurNom = nom.length() > 160 ? nom.substring(0, 160) : nom;
        this.faitLe = Instant.now();
    }
}
