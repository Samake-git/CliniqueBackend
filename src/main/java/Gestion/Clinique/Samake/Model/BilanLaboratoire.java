package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** Bilan (panel) : plusieurs examens du catalogue de la structure prescrits en une seule fois. */
@Getter
@Setter
@Entity
@Table(name = "bilan_laboratoire")
public class BilanLaboratoire extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 120)
    private String nom;
    /** Code du bilan proposé par le catalogue Keneyaso, s’il en provient. */
    @Column(length = 30)
    private String codeCatalogue;
    private boolean actif = true;
    @ElementCollection
    @CollectionTable(name = "bilan_laboratoire_examen", joinColumns = @JoinColumn(name = "bilan_id"))
    @OrderColumn(name = "position")
    @Column(name = "type_analyse_id", nullable = false)
    private List<Integer> typeIds = new ArrayList<>();
}
