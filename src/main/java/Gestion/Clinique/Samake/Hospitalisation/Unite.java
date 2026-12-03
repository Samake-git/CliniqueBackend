package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;

/** Service d'hospitalisation (médecine, pédiatrie, maternité…). */
@Entity
@Table(name = "unite_hospitalisation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Unite extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 80)
    private String nom;
    @Column(length = 200)
    private String description;
    private boolean actif = true;

    public Unite(String nom, String description) {
        this.nom = nom;
        this.description = description;
    }

    public void modifier(String nom, String description, boolean actif) {
        this.nom = nom;
        this.description = description;
        this.actif = actif;
    }
}
