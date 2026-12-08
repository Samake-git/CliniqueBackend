package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;
import java.time.Instant;

/** Acte, soin ou fourniture facturé pendant le séjour ; une erreur s'annule avec un motif, sans effacement. */
@Entity
@Table(name = "acte_sejour")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ActeSejour extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sejour_id", nullable = false)
    private Sejour sejour;
    @Column(nullable = false, length = 120)
    private String libelle;
    private int quantite;
    private long prixUnitaire;
    private Instant ajouteLe;
    private Long auteur;
    private Instant annuleLe;
    private Long annulePar;
    @Column(length = 300)
    private String motifAnnulation;

    public ActeSejour(Sejour sejour, String libelle, int quantite, long prixUnitaire, Long auteur) {
        this.sejour = sejour;
        this.libelle = libelle;
        this.quantite = quantite;
        this.prixUnitaire = prixUnitaire;
        this.auteur = auteur;
        this.ajouteLe = Instant.now();
    }

    public long montant() { return annuleLe == null ? quantite * prixUnitaire : 0; }

    public void annuler(Long auteur, String motif) {
        this.annuleLe = Instant.now();
        this.annulePar = auteur;
        this.motifAnnulation = motif;
    }
}
