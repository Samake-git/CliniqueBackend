package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Fournisseur ou bénéficiaire régulier (grossiste, EDM, propriétaire, technicien…). */
@Entity
@Table(name = "fournisseur_depense")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Fournisseur extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 120)
    private String nom;
    @Column(length = 30)
    private String telephone;
    @Column(length = 160)
    private String adresse;
    /** Numéro d'identification fiscale. */
    @Column(length = 40)
    private String nif;
    /** Compte bancaire ou numéro Mobile Money pour les paiements. */
    @Column(length = 80)
    private String comptePaiement;
    @Column(length = 300)
    private String note;
    private boolean actif = true;

    public Fournisseur(String nom) { this.nom = nom; }

    public void modifier(String nom, String telephone, String adresse, String nif, String comptePaiement, String note, boolean actif) {
        this.nom = nom;
        this.telephone = telephone;
        this.adresse = adresse;
        this.nif = nif;
        this.comptePaiement = comptePaiement;
        this.note = note;
        this.actif = actif;
    }
}
