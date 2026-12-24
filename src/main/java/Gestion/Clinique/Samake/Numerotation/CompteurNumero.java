package Gestion.Clinique.Samake.Numerotation;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;

/** Dernier numéro donné par une structure pour une série ({@code annee} = 0 quand la série ne recommence pas chaque année). */
@Entity
@Table(name = "compteur_numero", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "genre", "annee"}))
public class CompteurNumero extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 30)
    private String genre;
    @Column(nullable = false)
    private int annee;
    @Column(nullable = false)
    private long dernier;
}
