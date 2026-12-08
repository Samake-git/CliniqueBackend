package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;

/** Organisme payeur : AMO, INPS, mutuelle, entreprise conventionnée ou assureur privé. */
@Entity
@Table(name = "organisme_assurance")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Organisme extends StructureEntity {
    public enum Type { AMO, INPS, MUTUELLE, ENTREPRISE, ASSUREUR_PRIVE, AUTRE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 120)
    private String nom;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;
    @Column(length = 30)
    private String telephone;
    @Column(length = 120)
    private String email;
    @Column(length = 200)
    private String adresse;
    /** Délai de paiement contractuel d'un bordereau, en jours. */
    private int delaiPaiementJours;
    private boolean actif = true;

    public Organisme(String nom, Type type) {
        this.nom = nom;
        this.type = type;
    }

    public void modifier(String nom, Type type, String telephone, String email, String adresse, int delai, boolean actif) {
        this.nom = nom;
        this.type = type;
        this.telephone = telephone;
        this.email = email;
        this.adresse = adresse;
        this.delaiPaiementJours = delai;
        this.actif = actif;
    }
}
