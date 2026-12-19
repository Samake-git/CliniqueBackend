package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Hospitalisation.ActeSejour;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Prise d'un médicament ou réalisation d'un soin, tracée avec l'infirmier ; une erreur s'annule avec un motif. */
@Entity
@Table(name = "administration_soin", uniqueConstraints = @UniqueConstraint(name = "uk_administration_soin_reference",
        columnNames = {"tenant_id", "reference"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Administration extends StructureEntity {
    public enum Statut { ADMINISTRE, NON_ADMINISTRE, REFUSE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ligne_id", nullable = false)
    private LigneTraitement ligne;
    private Instant prevueLe;
    @Column(nullable = false)
    private Instant faiteLe;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Statut statut;
    private int quantite;
    @Column(length = 300)
    private String commentaire;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;
    @Column(nullable = false, length = 36)
    private String reference;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "acte_id")
    private ActeSejour acte;
    private Instant annuleLe;
    private Long annulePar;
    @Column(length = 300)
    private String motifAnnulation;

    Administration(LigneTraitement ligne, Instant prevueLe, Statut statut, int quantite, String commentaire, Long auteur,
                   String auteurNom, String reference) {
        this.ligne = ligne;
        this.prevueLe = prevueLe;
        this.faiteLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
        this.statut = statut;
        this.quantite = quantite;
        this.commentaire = commentaire;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.reference = reference;
    }

    void facturer(ActeSejour acte) { this.acte = acte; }

    void annuler(Long auteur, String motif) {
        this.annuleLe = Instant.now();
        this.annulePar = auteur;
        this.motifAnnulation = motif;
    }
}
