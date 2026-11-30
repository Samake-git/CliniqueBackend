package Gestion.Clinique.Samake.Model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

import java.util.List;

@Data
@Entity
public class Patient extends Utilisateur{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private int age;
    private String poids;
    private String ethenie;

    @Enumerated(EnumType.STRING)
    private StatusCompte status;

    @ManyToOne
    @JoinColumn(name = "Createur_id")
    @JsonIgnore
    private Utilisateur createur;

    @OneToMany(mappedBy = "patient")
    @JsonIgnore
    private List<Consultation> consultations;

    @Override
    public boolean isEnabled() {
        return status != StatusCompte.DESACTIVE;
    }

}
