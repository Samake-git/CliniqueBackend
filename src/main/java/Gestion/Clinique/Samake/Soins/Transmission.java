package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Transmission écrite entre équipes : observation, soin réalisé, incident ou consigne. */
@Entity
@Table(name = "transmission_soin")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Transmission extends StructureEntity {
    public enum Categorie { OBSERVATION, SOIN, INCIDENT, CONSIGNE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sejour_id", nullable = false)
    private Sejour sejour;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Categorie categorie;
    @Column(nullable = false, length = 2000)
    private String texte;
    private Instant creeLe;
    private Long auteur;
    @Column(length = 120)
    private String auteurNom;

    Transmission(Sejour sejour, Categorie categorie, String texte, Long auteur, String auteurNom) {
        this.sejour = sejour;
        this.categorie = categorie;
        this.texte = texte;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
    }
}
