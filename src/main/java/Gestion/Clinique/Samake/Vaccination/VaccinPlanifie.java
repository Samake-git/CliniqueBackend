package Gestion.Clinique.Samake.Vaccination;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Une dose du calendrier vaccinal de la structure (PEV). Le calendrier par défaut suit le PEV du Mali ; la direction
 * peut l'adapter (âges, activation d'un vaccin introduit dans son district) sans toucher aux doses déjà enregistrées.
 */
@Entity
@Table(name = "vaccin_planifie", uniqueConstraints = @UniqueConstraint(name = "uk_vaccin_planifie_code", columnNames = {"tenant_id", "code"}))
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VaccinPlanifie extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Ex. PENTA1 : identifiant stable de la dose. */
    @Column(nullable = false, length = 20)
    private String code;
    /** Ex. Penta : regroupe les doses d'une même série. */
    @Column(nullable = false, length = 30)
    private String antigene;
    @Column(nullable = false)
    private int dose;
    @Column(nullable = false, length = 120)
    private String libelle;
    @Column(length = 200)
    private String maladies;
    /** Âge recommandé, en jours depuis la naissance. */
    @Column(name = "age_jours", nullable = false)
    private int ageJours;
    /** Au-delà de cet âge la dose ne se donne plus (null : pas de limite). */
    @Column(name = "age_max_jours")
    private Integer ageMaxJours;
    /** Délai minimal après la dose précédente de la même série. */
    @Column(name = "intervalle_min_jours", nullable = false)
    private int intervalleMinJours;
    @Column(length = 40)
    private String voie;
    @Column(length = 60)
    private String site;
    @Column(length = 300)
    private String remarque;
    @Column(nullable = false)
    private boolean actif;
    @Column(nullable = false)
    private int ordre;

    VaccinPlanifie(String code, String antigene, int dose, String libelle, String maladies, int ageJours, Integer ageMaxJours,
                   int intervalleMinJours, String voie, String site, boolean actif, int ordre, String remarque) {
        this.code = code;
        this.antigene = antigene;
        this.dose = dose;
        this.libelle = libelle;
        this.maladies = maladies;
        this.ageJours = ageJours;
        this.ageMaxJours = ageMaxJours;
        this.intervalleMinJours = intervalleMinJours;
        this.voie = voie;
        this.site = site;
        this.actif = actif;
        this.ordre = ordre;
        this.remarque = remarque;
    }
}
