package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Charge qui revient chaque mois (loyer, salaires, internet, gardiennage…) : proposée à l'enregistrement à son échéance. */
@Entity
@Table(name = "depense_recurrente")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DepenseRecurrente extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 200)
    private String libelle;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "categorie_id", nullable = false)
    private CategorieDepense categorie;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fournisseur_id")
    private Fournisseur fournisseur;
    private long montant;
    @Column(nullable = false, length = 30)
    private String service;
    /** Jour d'échéance dans le mois (1 à 28). */
    private int jour;
    private boolean actif = true;
    /** Dernier mois enregistré, au format AAAA-MM. */
    @Column(length = 7)
    private String dernierePeriode;

    public DepenseRecurrente(String libelle) { this.libelle = libelle; }

    public void modifier(String libelle, CategorieDepense categorie, Fournisseur fournisseur, long montant, String service, int jour, boolean actif) {
        this.libelle = libelle;
        this.categorie = categorie;
        this.fournisseur = fournisseur;
        this.montant = montant;
        this.service = service;
        this.jour = jour;
        this.actif = actif;
    }

    public void enregistree(String periode) { this.dernierePeriode = periode; }
}
