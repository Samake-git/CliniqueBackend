package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Dernier numéro de dossier attribué par une structure pour une année donnée. */
@Entity
@Table(name = "compteur_dossier", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "annee"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CompteurDossier extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private int annee;
    @Column(nullable = false)
    private int dernier;

    CompteurDossier(int annee) {
        this.annee = annee;
    }

    int suivant() {
        return ++dernier;
    }
}
