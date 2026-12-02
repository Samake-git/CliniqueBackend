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
    @JsonIgnore
    @ElementCollection
    @CollectionTable(name = "type_analyse_reference", joinColumns = @JoinColumn(name = "type_analyse_id"))
    @OrderColumn(name = "position")
    private List<ReferenceLaboratoire> references = new ArrayList<>();
}
