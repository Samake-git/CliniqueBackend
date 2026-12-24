package Gestion.Clinique.Samake.Model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.Data;

import java.util.Date;

@Data
@Entity
public class ResultatExamen extends StructureEntity  {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    private Date dateExamen;
    @Column(length = 360)
    private String nomExamen;
    @Column(length = 2000)
    private String resultat;
    private String unite;
    private String norme;
    @Column(length = 120)
    private String contexteReference;
    @Column(length = 1000)
    private String commentaire;
    private Integer versionRapport;
    @Enumerated(EnumType.STRING)
    private ReferenceLaboratoire.Classement classement;

    @ManyToOne
    @JoinColumn(name = "laborantin_id", nullable = false)
    private Utilisateur user;

    @ManyToOne
    @JoinColumn(name = "analyse_id")
    private Analyse analyse;

}
