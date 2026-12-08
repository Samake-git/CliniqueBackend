package Gestion.Clinique.Samake.Model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@Entity
public class TypeAnalyse extends StructureEntity  {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;
    private String nom;
    private float prix;
    /** Discipline du compte rendu (Hématologie, Biochimie…) et code de l’examen dans le catalogue de référence. */
    @Column(length = 60)
    private String discipline;
    @Column(length = 30)
    private String codeCatalogue;
    @Column(length = 120)
    private String echantillon;
    @Column(length = 20)
    private String loinc;
    /** Délais de rendu cibles en minutes, comptés depuis la réception de l’échantillon (routine et urgence). */
    private Integer delaiRoutine;
    private Integer delaiUrgence;
    @JsonIgnore
    @ElementCollection
    @CollectionTable(name = "type_analyse_reference", joinColumns = @JoinColumn(name = "type_analyse_id"))
    @OrderColumn(name = "position")
    private List<ReferenceLaboratoire> references = new ArrayList<>();
}
