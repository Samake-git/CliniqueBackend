package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Relevé de surveillance (constantes) pendant le séjour. */
@Entity
@Table(name = "constante_soin")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConstanteSoin extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sejour_id", nullable = false)
    private Sejour sejour;
    @Column(nullable = false)
    private Instant priseLe;
    private Double temperature;
    private Integer tensionSystolique;
    private Integer tensionDiastolique;
    private Integer pouls;
    private Integer frequenceRespiratoire;
    private Integer saturation;
    private Double glycemie;
    private Integer diurese;
    private Integer douleur;
    @Column(length = 300)
    private String commentaire;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;

    ConstanteSoin(Sejour sejour, Double temperature, Integer tensionSystolique, Integer tensionDiastolique, Integer pouls,
                  Integer frequenceRespiratoire, Integer saturation, Double glycemie, Integer diurese, Integer douleur,
                  String commentaire, Long auteur, String auteurNom) {
        this.sejour = sejour;
        this.priseLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
        this.temperature = temperature;
        this.tensionSystolique = tensionSystolique;
        this.tensionDiastolique = tensionDiastolique;
        this.pouls = pouls;
        this.frequenceRespiratoire = frequenceRespiratoire;
        this.saturation = saturation;
        this.glycemie = glycemie;
        this.diurese = diurese;
        this.douleur = douleur;
        this.commentaire = commentaire;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
    }
}
