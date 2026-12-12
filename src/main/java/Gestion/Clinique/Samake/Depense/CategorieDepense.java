package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Catégorie de charge, rattachée à un compte du plan comptable SYSCOHADA, avec son budget mensuel. */
@Entity
@Table(name = "categorie_depense", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "libelle"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CategorieDepense extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String libelle;
    /** Compte SYSCOHADA (ex. 6011, 6052, 661). */
    @Column(length = 12)
    private String compte;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Groupe groupe;
    /** Budget mensuel en FCFA ; 0 = pas de budget suivi. */
    private long budgetMensuel;
    private boolean actif = true;

    public enum Groupe {
        ACHATS("Achats (médicaments, consommables, réactifs)"), PERSONNEL("Personnel"), FONCTIONNEMENT("Fonctionnement (loyer, eau, électricité…)"),
        EQUIPEMENT("Équipement et maintenance"), SERVICES("Services extérieurs"), IMPOTS("Impôts et taxes"), FINANCIER("Frais financiers"),
        AUTRE("Autres charges");
        public final String libelle;
        Groupe(String libelle) { this.libelle = libelle; }
    }

    public CategorieDepense(String libelle, String compte, Groupe groupe, long budgetMensuel) {
        modifier(libelle, compte, groupe, budgetMensuel, true);
    }

    public void modifier(String libelle, String compte, Groupe groupe, long budgetMensuel, boolean actif) {
        this.libelle = libelle;
        this.compte = compte;
        this.groupe = groupe;
        this.budgetMensuel = budgetMensuel;
        this.actif = actif;
    }
}
